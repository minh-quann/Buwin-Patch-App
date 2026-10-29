#!/usr/bin/env python3
"""Build the Facebook Java/Kotlin extension with javac, Compose and R8, optionally update a local MPP.
"""
import argparse
import copy
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import struct
import re
import tempfile
import importlib.util
from datetime import datetime, timezone
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]


def verify_host_callbacks(dex):
    """Check the shipped R8 output, which JVM tests cannot validate after relocation."""
    data = dex.read_bytes()
    def uint(offset): return struct.unpack_from('<I', data, offset)[0]
    strings_offset, types_offset = uint(60), uint(68)
    def descriptor(index):
        offset = uint(strings_offset + 4 * uint(types_offset + 4 * index))
        # Skip the ULEB128 UTF-16 length. DEX type descriptors here are ASCII.
        while data[offset] & 0x80: offset += 1
        offset += 1
        return data[offset:data.index(b'\0', offset)].decode('ascii')
    expected = {
        'Lapp/morphe/extension/facebook/download/ReelDownload;',
        'Lapp/morphe/extension/facebook/download/CommentGif;',
    }
    glass_interface = False
    for offset in range(uint(100), uint(100) + 32 * uint(96), 32):
        name = descriptor(uint(offset))
        if name == 'Lkotlin/jvm/functions/Function1;':
            raise ValueError('Host Function1 must remain a library dependency')
        if name == 'Lapp/morphe/extension/facebook/glass/abi/GlassFunction1;':
            glass_interface = True
        if name not in expected: continue
        interfaces = uint(offset + 12)
        names = [descriptor(struct.unpack_from('<H', data, interfaces + 4 + 2 * i)[0])
                 for i in range(uint(interfaces))] if interfaces else []
        if 'Lkotlin/jvm/functions/Function1;' not in names:
            raise ValueError('Host callback ABI was relocated: ' + name)
        expected.remove(name)
    if expected: raise ValueError('Missing host callbacks: ' + ', '.join(sorted(expected)))
    if not glass_interface: raise ValueError('Missing isolated Compose Function1')
    print('Verified shipped DEX callbacks use Facebook Function1 ABI')


def run(args):
    proc = subprocess.run([str(arg) for arg in args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        print("COMMAND FAILED:\n" + proc.stdout)
        raise subprocess.CalledProcessError(proc.returncode, " ".join(str(a) for a in args[:3]))


def jar_classes(directory, output):
    with ZipFile(output, 'w', ZIP_DEFLATED) as jar:
        for source in sorted(directory.rglob('*.class')):
            jar.write(source, source.relative_to(directory).as_posix())


def private_glass_function(data):
    """Separate Compose's Function1 before R8 from Facebook's public callback ABI.

    Facebook's Function1 extends an obfuscated marker, not our kotlin.Function.
    Sharing that interface breaks Kotlin's arity checks in the glass runtime.
    Only compiled Kotlin and bundled libraries pass through this transformation;
    Java callbacks continue implementing the host's original interface.
    """
    old = b'kotlin/jvm/functions/Function1'
    new = b'app/morphe/extension/facebook/glass/abi/GlassFunction1'
    result = bytearray(data[:10])
    count = struct.unpack_from('>H', data, 8)[0]
    offset, index = 10, 1
    sizes = {3:4, 4:4, 5:8, 6:8, 7:2, 8:2, 9:4, 10:4, 11:4,
             12:4, 15:3, 16:2, 17:4, 18:4, 19:2, 20:2}
    while index < count:
        tag = data[offset]
        result.append(tag)
        offset += 1
        if tag == 1:
            length = struct.unpack_from('>H', data, offset)[0]
            value = data[offset+2:offset+2+length]
            # Do not rename Function10 ... Function19 or other prefix matches.
            value = re.sub(re.escape(old) + rb'(?![0-9])', new, value)
            result.extend(struct.pack('>H', len(value)))
            result.extend(value)
            offset += 2 + length
        else:
            size = sizes[tag]
            result.extend(data[offset:offset+size])
            offset += size
            if tag in (5, 6): index += 1
        index += 1
    result.extend(data[offset:])
    return bytes(result)


def glass_program_jar(source, destination, kotlin_classes=None):
    with ZipFile(source) as original, ZipFile(destination, 'w', ZIP_DEFLATED) as result:
        for name in original.namelist():
            value = original.read(name)
            if name.endswith('.class') and (kotlin_classes is None or name in kotlin_classes):
                value = private_glass_function(value)
                if name == 'kotlin/jvm/functions/Function1.class':
                    name = 'app/morphe/extension/facebook/glass/abi/GlassFunction1.class'
            result.writestr(name, value)


def compile_kotlin(android, destination):
    """Compile native Compose before javac with the privately bundled Kotlin/runtime libraries."""
    sources = sorted((ROOT / 'extensions/facebook/src/main/kotlin').rglob('*.kt'))
    if not sources:
        return []
    artifacts = Path.home() / '.gradle/caches/modules-2/files-2.1'
    def cached(group, name, version=None):
        candidates = list((artifacts / group / name).glob((version or '*') + '/*/*.jar'))
        candidates = sorted(p for p in candidates if not p.name.endswith(('-sources.jar', '-javadoc.jar')))
        if not candidates:
            raise RuntimeError('Need cached Kotlin build dependency: ' + group + ':' + name)
        return candidates[-1]

    reviewed = artifacts / 'org.jetbrains.kotlin/kotlin-compiler-embeddable/2.4.21'
    version = '2.4.21' if reviewed.is_dir() else '2.4.10'
    compiler = cached('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', version)
    stdlib = cached('org.jetbrains.kotlin', 'kotlin-stdlib', version)
    annotations = cached('org.jetbrains', 'annotations', '26.1.0')
    android_annotations = cached('androidx.annotation', 'annotation-jvm')
    runtime = [compiler, stdlib, annotations]
    for group, name in [('org.jetbrains.kotlin', 'kotlin-script-runtime'),
                        ('org.jetbrains.kotlin', 'kotlin-reflect'),
                        ('org.jetbrains.intellij.deps', 'trove4j'),
                        ('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm')]:
        runtime.append(cached(group, name))
    spec = importlib.util.spec_from_file_location('glass_runtime', ROOT / 'scripts/glass-runtime.py')
    glass = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(glass)
    runtime_work = destination.parent / 'glass-runtime'
    if runtime_work.exists(): shutil.rmtree(runtime_work)
    runtime_work.mkdir()
    libraries = glass.inputs(runtime_work, android, run)
    sources += sorted((ROOT / 'extensions/facebook/src/glass/kotlin').rglob('*.kt'))
    core = ROOT.parents[1] / 'shared/glass-core/src/main/kotlin'
    if not core.is_dir(): raise RuntimeError('Missing monorepo shared/glass-core sources')
    sources += sorted(core.rglob('*.kt'))
    plugin = cached('org.jetbrains.kotlin', 'kotlin-compose-compiler-plugin-embeddable', version)
    run(['java', '-cp', os.pathsep.join(map(str, runtime)),
         'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
         '-jvm-target', '17', '-module-name', 'buwin_facebook_glass',
         '-Xjava-source-roots=' + ','.join(str(ROOT / path) for path in (
             'extensions/facebook/src/main/java', 'extensions/shared/library/src/main/java')),
         '-Xplugin=' + str(plugin),
         '-classpath', os.pathsep.join(map(str, [android, stdlib, annotations, android_annotations, *libraries])),
         '-d', destination, *sources])
    print('Compiled', len(sources), 'native Kotlin sources')
    return [stdlib, annotations, android_annotations, *libraries]


def update_cache(cache, dex):
    # The patcher loads shared.mpe before facebook.mpe and keeps its shared
    # classes. Updating Facebook alone leaves L10nTranslations (and other
    # shared code) stale even when the new strings exist in facebook.mpe.
    shared = dex.with_name('shared.dex')
    if not shared.is_file():
        raise ValueError('Missing shared.dex: rebuild both extension payloads before updating the bundle')
    replacements = {'extensions/facebook.mpe': dex.read_bytes(),
                    'extensions/shared.mpe': shared.read_bytes()}
    with ZipFile(cache) as original:
        names = original.namelist()
        if any(names.count(name) != 1 for name in replacements) or len(names) != len(set(names)):
            raise ValueError('Expected one Facebook and one shared extension, without duplicate ZIP entries')
        if any(n.upper().endswith(('.SF', '.RSA', '.DSA', '.EC')) for n in names):
            raise ValueError('Refusing to invalidate a signed bundle')
        stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%S%fZ')
        backup = cache.with_name(cache.name + '.backup-' + stamp)
        shutil.copy2(cache, backup)
        handle, temp_name = tempfile.mkstemp(prefix=cache.name + '.', dir=cache.parent)
        os.close(handle)
        temporary = Path(temp_name)
        try:
            with ZipFile(temporary, 'w') as result:
                result.comment = original.comment
                for entry in original.infolist():
                    result.writestr(copy.copy(entry), replacements[entry.filename]
                                    if entry.filename in replacements else original.read(entry))
            with ZipFile(temporary) as result:
                if result.testzip() is not None:
                    raise ValueError('Updated archive failed its CRC check')
                for name, data in replacements.items():
                    assert result.read(name) == data
                for entry in original.infolist():
                    if entry.filename not in replacements:
                        assert result.read(entry.filename) == original.read(entry)
            shutil.copymode(cache, temporary)
            os.replace(temporary, cache)
        finally:
            temporary.unlink(missing_ok=True)
    print('Cache verified:', cache)
    print('Backup:', backup)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, default=Path(os.environ.get(
        'ANDROID_HOME', str(Path.home() / 'Android/Sdk'))))
    parser.add_argument('--android-platform', default='android-36')
    parser.add_argument('--build-tools', default='37.0.0')
    parser.add_argument('--output', type=Path, default=ROOT / 'extensions/facebook/build/local-extension')
    parser.add_argument('--cache', type=Path, help='Local MPP to back up and update after compilation')
    args = parser.parse_args()
    android = args.sdk / 'platforms' / args.android_platform / 'android.jar'
    d8 = args.sdk / 'build-tools' / args.build_tools / 'd8'
    annotations = list((Path.home() / '.gradle/caches/modules-2/files-2.1/androidx.annotation/annotation-jvm').glob('*/*/*.jar'))
    annotations = sorted(p for p in annotations if not p.name.endswith(('-sources.jar', '-javadoc.jar')))
    if not android.is_file() or not d8.is_file() or not annotations:
        raise SystemExit('Need Android SDK platform/build-tools and cached androidx annotation-jvm')
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='compile-', dir=output) as temporary:
        work = Path(temporary)
        classes = work / 'classes'
        classes.mkdir()
        generated = work / 'generated'
        notice_file = ROOT / 'NOTICE'
        notice_text = notice_file.read_text(encoding='utf-8') if notice_file.is_file() else ''
        escaped = []
        for ch in notice_text:
            if ch == '\\': escaped.append('\\\\')
            elif ch == '"': escaped.append('\\"')
            elif ch == '\n': escaped.append('\\n')
            elif ord(ch) < 0x20 or ord(ch) > 0x7e: escaped.append(f'\\u{ord(ch):04x}')
            else: escaped.append(ch)
        literal = ''.join(escaped)
        notice_dir = generated / 'app/morphe/extension/facebook/settings'
        notice_dir.mkdir(parents=True, exist_ok=True)
        (notice_dir / 'LicenseNotice.java').write_text(
            f"package app.morphe.extension.facebook.settings;\n\n"
            f"public final class LicenseNotice {{\n"
            f"    public static final String TEXT = \"{literal}\";\n"
            f"    private LicenseNotice() {{}}\n"
            f"}}\n", encoding='utf-8'
        )
        def compile_java(directories, destination, classpath):
            sources = sorted(p for directory in directories for p in (ROOT / directory if isinstance(directory, str) else directory).rglob('*.java'))
            source_list = work / (destination.name + '.txt')
            source_list.write_text('\n'.join('"' + str(p) + '"' for p in sources))
            run(['javac', '-encoding', 'UTF-8', '-source', '17', '-target', '17',
                 '-cp', os.pathsep.join(map(str, classpath)), '-d', destination, '@' + str(source_list)])
            print('Compiled', len(sources), 'Java sources into', destination.name)
        kotlin_dependencies = compile_kotlin(android, classes)
        kotlin_classes = {p.relative_to(classes).as_posix() for p in classes.rglob('*.class')}
        compile_java(['extensions/shared/library/src/main/java', 'extensions/facebook/src/main/java', generated],
                     classes, [android, classes, annotations[-1], *kotlin_dependencies])
        shared_jar = work / 'shared-extension.jar'
        with ZipFile(shared_jar, 'w', ZIP_DEFLATED) as jar:
            for source in sorted((classes / 'app/morphe/extension/shared').rglob('*.class')):
                jar.write(source, source.relative_to(classes).as_posix())
        shared_dex_directory = work / 'shared-dex'
        shared_dex_directory.mkdir()
        run([d8, '--release', '--min-api', '30', '--lib', android,
             '--output', shared_dex_directory, shared_jar])
        shared_dexes = list(shared_dex_directory.glob('*.dex'))
        if len(shared_dexes) != 1:
            raise ValueError('Expected a single shared extension DEX')
        shutil.copy2(shared_dexes[0], output / 'shared.dex')
        jar_classes(classes, work / 'extension.jar')
        # Match the two-payload patcher layout. Shared classes are library
        # dependencies of Facebook, not a second set of program definitions.
        # Otherwise independently desugared synthetic classes can collide when
        # the patcher merges shared.mpe first.
        facebook_input = work / 'facebook-extension.jar'
        with ZipFile(work / 'extension.jar') as original, ZipFile(facebook_input, 'w', ZIP_DEFLATED) as jar:
            for name in original.namelist():
                if not name.startswith('app/morphe/extension/shared/'):
                    jar.writestr(name, original.read(name))
        dex_directory = work / 'dex'
        dex_directory.mkdir()
        rules = work / 'glass-r8.pro'
        rules.write_text('''-keep class app.morphe.extension.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-repackageclasses app.morphe.extension.facebook.glass.runtime
-dontwarn org.jetbrains.annotations.**
-dontwarn org.intellij.lang.annotations.**
-dontwarn android.view.DisplayListCanvas
-dontwarn android.view.RenderNode
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**

''')
        program = [p for p in kotlin_dependencies if p.parent.name == 'glass-runtime']
        isolated = work / 'isolated'
        isolated.mkdir()
        inputs = []
        for source in [facebook_input, *program]:
            destination = isolated / source.name
            glass_program_jar(source, destination,
                              kotlin_classes if source == facebook_input else None)
            inputs.append(destination)
        # Model only Facebook's stable public API. Its marker superclass has an
        # app-specific name, so no Kotlin marker dependency belongs in this stub.
        abi_source = work / 'host-abi-src/kotlin/jvm/functions/Function1.java'
        abi_source.parent.mkdir(parents=True)
        abi_source.write_text('package kotlin.jvm.functions; public interface Function1<P,R> { R invoke(P value); }')
        abi_classes = work / 'host-abi-classes'
        abi_classes.mkdir()
        run(['javac', '-source', '17', '-target', '17', '-d', abi_classes, abi_source])
        abi_jar = work / 'host-abi.jar'
        jar_classes(abi_classes, abi_jar)
        r8 = args.sdk / 'build-tools' / args.build_tools / 'lib/d8.jar'
        run(['java', '-Xmx5g', '-cp', r8, 'com.android.tools.r8.R8', '--release',
             '--min-api', '23', '--lib', android, '--lib', abi_jar, '--lib', shared_jar,
             '--pg-conf', rules, '--output', dex_directory, *inputs])
        dexes = list(dex_directory.glob('*.dex'))
        if len(dexes) != 1:
            raise ValueError('Expected a single extension DEX')
        dex = output / 'classes.dex'
        shutil.copy2(dexes[0], dex)
        # Keep the exact pre-R8 classes for offline JVM regression tests.
        shutil.copy2(work / 'extension.jar', output / 'extension.jar')
        assert dex.read_bytes().startswith(b'dex\n')
        verify_host_callbacks(dex)
    print('DEX:', dex)
    print('SHA256:', hashlib.sha256(dex.read_bytes()).hexdigest())
    if args.cache:
        update_cache(args.cache.resolve(), dex)


if __name__ == '__main__':
    main()
