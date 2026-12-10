#!/usr/bin/env python3
"""Run the pure Java packet/DNS tests, without simulating a real Android phone."""
import argparse,pathlib,subprocess
p=argparse.ArgumentParser();p.add_argument('--jdk',required=True);p.add_argument('--out',required=True);a=p.parse_args()
s=pathlib.Path(__file__).resolve().parent;j=pathlib.Path(a.jdk).resolve();d=pathlib.Path(a.out).resolve();d.mkdir(parents=True,exist_ok=True)
files=list((s/'java/ip').glob('*.java'))+[s/'java/org/local/hongguofilter/DnsCodec.java',s/'java/org/local/hongguofilter/PacketCodec.java',s/'java/org/local/hongguofilter/StopSequence.java',s/'java/org/local/hongguofilter/HandoverPolicy.java']+list((s/'tests').rglob('*.java'))
subprocess.run([str(j/'bin/javac'),'-encoding','UTF-8','-d',str(d),*[str(x) for x in files]],check=True)
subprocess.run([str(j/'bin/java'),'-cp',str(d),'org.local.hongguofilter.CoreTest',str(s/'assets/rules.txt')],check=True)
subprocess.run([str(j/'bin/java'),'-cp',str(d),'org.local.hongguofilter.ControlPacketTest'],check=True)
subprocess.run([str(j/'bin/java'),'-cp',str(d),'org.local.hongguofilter.StopSequenceTest'],check=True)
subprocess.run([str(j/'bin/java'),'-cp',str(d),'org.local.hongguofilter.HandoverTest'],check=True)
