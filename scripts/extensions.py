"""Local Java extension compiler for the two imported Java-only projects."""
from pathlib import Path
import json,os,re,subprocess,shutil
from zipfile import ZipFile,ZIP_DEFLATED
from build import ROOT,artifact,run,jar_tree

def compile_plain(app,sdk,out):
    root=ROOT/'apps'/app
    target=out/'extensions'/app;target.mkdir(parents=True,exist_ok=True)
    classes=target/'classes'
    if classes.exists():shutil.rmtree(classes)
    classes.mkdir()
    generated=target/'generated';generated.mkdir(exist_ok=True)
    script=(root/f'extensions/{app}/build.gradle.kts').read_text()
    package=re.search(r'directory = outputDir.get\(\).asFile.resolve\("([^"]+)"\)',script)[1]
    notice=generated/package/'LicenseNotice.java';notice.parent.mkdir(parents=True,exist_ok=True)
    notice.write_text('package '+package.replace('/','.')+'; public final class LicenseNotice { public static final String TEXT = '+json.dumps((root/'NOTICE').read_text(),ensure_ascii=True)+'; }')
    sources=list((root/f'extensions/{app}/src/main/java').rglob('*.java'))+list((root/'extensions/shared/library/src/main/java').rglob('*.java'))+[notice]
    android=sdk/'platforms/android-37.0/android.jar'
    deps=[android,artifact('androidx.annotation','annotation-jvm'),artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.10')]
    listing=target/'sources.txt';listing.write_text('\n'.join('"'+str(p)+'"' for p in sources))
    run(['javac','-encoding','UTF-8','-source','17','-target','17','-cp',os.pathsep.join(map(str,deps)),'-d',classes,'@'+str(listing)])
    print(f'{app}: compiled {len(sources)} Java sources',flush=True)
    jar_tree(classes,target/'extension.jar')
    for part in ['shared',app]:
        program=target/(part+'.jar')
        with ZipFile(program,'w',ZIP_DEFLATED) as z:
            for source in sorted(classes.rglob('*.class')):
                rel=source.relative_to(classes).as_posix()
                is_shared='/extension/shared/' in rel
                if (part=='shared')==is_shared:z.write(source,rel)
        dex=target/(part+'-dex');dex.mkdir(exist_ok=True)
        run([sdk/'build-tools/37.0.0/d8','--release','--min-api','28','--lib',android,'--classpath',target/'extension.jar','--output',dex,program])
        dexes=list(dex.glob('*.dex'))
        if len(dexes)!=1:raise RuntimeError('Expected one '+part+' DEX')
        shutil.copy2(dexes[0],target/(part+'.mpe'))
    return target
if __name__=='__main__':
    import sys
    compile_plain(sys.argv[1],Path.home()/'Android/Sdk',ROOT/'build')
