#!/usr/bin/env python3
"""Offline deterministic tests of the shared Compose animation controller at 60/120 Hz."""
import re
import os
from pathlib import Path
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path.home() / '.gradle/caches/modules-2/files-2.1'
WORK = ROOT / 'build/pill-motion-tests'
WORK.mkdir(parents=True, exist_ok=True)
def version_key(path):
    return tuple(map(int, re.findall(r'\d+', path.parent.parent.name)))

def cached(group, artifact):
    paths = [p for p in (CACHE / group / artifact).glob('*/*/*.jar')
             if not any(x in p.name for x in ('sources', 'javadoc'))]
    return max(paths, key=version_key)

runtime = [cached(g, a) for g, a in [
    ('org.jetbrains.kotlin', 'kotlin-compiler-embeddable'),
    ('org.jetbrains.kotlin', 'kotlin-stdlib'),
    ('org.jetbrains.kotlin', 'kotlin-script-runtime'),
    ('org.jetbrains.kotlin', 'kotlin-reflect'),
    ('org.jetbrains.intellij.deps', 'trove4j'),
    ('org.jetbrains', 'annotations'),
    ('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm')]]
libs = [runtime[1], runtime[-1], runtime[-2]]
for group, artifact in [('androidx.compose.runtime', 'runtime-android'),
                         ('androidx.compose.animation', 'animation-core-android'),
                         ('androidx.compose.ui', 'ui-android'),
                         ('androidx.compose.ui', 'ui-unit-android'),
                         ('androidx.compose.ui', 'ui-geometry-android'),
                         ('androidx.compose.ui', 'ui-util-android'),
                         ('androidx.collection', 'collection-jvm')]:
    paths = [p for p in (CACHE / group / artifact).glob('*/*/*')
             if p.suffix in ('.jar', '.aar') and not any(x in p.name for x in ('sources', 'javadoc'))]
    if group.startswith('androidx.compose.'):
        paths = [p for p in paths if p.parent.parent.name == '1.12.0']
    source = max(paths, key=version_key)
    if source.suffix == '.aar':
        target = WORK / (artifact + '.jar')
        with ZipFile(source) as archive: target.write_bytes(archive.read('classes.jar'))
        source = target
    libs.append(source)
libs.append(cached('org.robolectric', 'android-all'))
cp = os.pathsep.join(map(str, libs))
subprocess.run(['java', '-cp', os.pathsep.join(map(str, runtime)),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
    '-classpath', cp, '-d', str(WORK / 'classes'),
    str(ROOT / 'shared/glass-core/src/main/kotlin/app/buwin/glass/LiquidPillMotion.kt'),
    str(ROOT / 'shared/glass-core/src/test/kotlin/app/buwin/glass/LiquidPillMotionTest.kt')], check=True)
subprocess.run(['java', '-cp', str(WORK / 'classes') + os.pathsep + cp,
    'app.buwin.glass.LiquidPillMotionTestKt'], check=True, timeout=60)
