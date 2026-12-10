#!/usr/bin/env python3
"""Offline build. Supply local official JDK 17, SDK 36 platform and build-tools 36."""
import argparse, pathlib, subprocess, shutil, zipfile

p=argparse.ArgumentParser()
p.add_argument('--jdk',required=True)
p.add_argument('--platform',required=True,help='Directory containing android.jar')
p.add_argument('--tools',required=True,help='Directory containing aapt2 and lib/d8.jar')
p.add_argument('--out',required=True)
a=p.parse_args()
root=pathlib.Path(__file__).resolve().parent
out=pathlib.Path(a.out).resolve();out.mkdir(parents=True,exist_ok=True)
work=out/'build';work.mkdir(exist_ok=True)
jdk=pathlib.Path(a.jdk).resolve();sdk=pathlib.Path(a.platform).resolve();bt=pathlib.Path(a.tools).resolve()
def run(args): subprocess.run([str(x) for x in args],check=True,cwd=root)
# Embed corresponding source and GPL license with every APK; never collect files outside this allowlist.
source_files=[root/n for n in ['AndroidManifest.xml','LICENSE','README.md','UPSTREAM.json','build.py','test.py','assets/rules.txt']]
source_files+=list((root/'java').rglob('*.java'))+list((root/'tests').rglob('*.java'))+list((root/'res').rglob('*.xml'))
with zipfile.ZipFile(root/'assets/source.zip','w',zipfile.ZIP_DEFLATED) as z:
    for f in sorted(source_files):
        info=zipfile.ZipInfo(f.relative_to(root).as_posix(),date_time=(2026,12,4,0,0,0))
        info.compress_type=zipfile.ZIP_DEFLATED
        z.writestr(info,f.read_bytes())
shutil.copy2(root/'assets/source.zip',out/'hongguo-android-v0.1.4-source.zip')
classes=work/'classes';classes.mkdir(exist_ok=True)
files=sorted((root/'java').rglob('*.java'))
run([jdk/'bin/javac','-encoding','UTF-8','-source','8','-target','8','-Xlint:deprecation','-cp',sdk/'android.jar','-d',classes,*files])
jar=work/'classes.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    for f in sorted(classes.rglob('*.class')):z.write(f,f.relative_to(classes))
dex=work/'dex';dex.mkdir(exist_ok=True)
run([jdk/'bin/java','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','26','--lib',sdk/'android.jar','--output',dex,jar])
res=work/'resources.apk'
run([bt/'aapt2','compile','--dir',root/'res','-o',work/'compiled-res.zip'])
run([bt/'aapt2','link','--manifest',root/'AndroidManifest.xml','-I',sdk/'android.jar','-A',root/'assets','-R',work/'compiled-res.zip','--auto-add-overlay','-o',res])
unsigned=work/'unsigned.apk';shutil.copy2(res,unsigned)
with zipfile.ZipFile(unsigned,'a',zipfile.ZIP_DEFLATED) as z:
    for f in sorted(dex.glob('*.dex')):z.write(f,f.name)
run([bt/'zipalign','-f','-p','4',unsigned,out/'hongguo-android-candidate-unsigned.apk'])
print('UNSIGNED_APK_BUILT')
