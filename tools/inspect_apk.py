#!/usr/bin/env python3
"""Inspect actual APK ELF LOAD segments and uncompressed ZIP alignment. No runtime claim."""
import argparse, json, pathlib, struct, zipfile

def inspect(path):
    results=[]
    with zipfile.ZipFile(path) as apk, open(path,'rb') as raw:
        for info in apk.infolist():
            if not info.filename.endswith('.so'): continue
            data=apk.read(info)
            if data[:4]!=b'\x7fELF': raise ValueError('Not ELF: '+info.filename)
            endian='<' if data[5]==1 else '>'
            is64=data[4]==2
            phoff=struct.unpack_from(endian+('Q' if is64 else 'I'),data,32 if is64 else 28)[0]
            entsize,count=struct.unpack_from(endian+'HH',data,54 if is64 else 42)
            segments=[]
            for i in range(count):
                offset=phoff+i*entsize
                fields=struct.unpack_from(endian+('IIQQQQQQ' if is64 else 'IIIIIIII'),data,offset)
                if fields[0]==1:
                    fileoff,vaddr,align=(fields[2],fields[3],fields[7]) if is64 else (fields[1],fields[2],fields[7])
                    segments.append({'offset':fileoff,'vaddr':vaddr,'alignment':align,'aligned_16k':align>=16384 and fileoff%16384==vaddr%16384})
            raw.seek(info.header_offset+26); namesize,extrasize=struct.unpack('<HH',raw.read(4))
            data_offset=info.header_offset+30+namesize+extrasize
            compressed=info.compress_type!=zipfile.ZIP_STORED
            results.append({'entry':info.filename,'elf_bits':64 if is64 else 32,'load_segments':segments,'elf_16k':bool(segments) and all(s['aligned_16k'] for s in segments),'zip_compressed':compressed,'zip_data_offset':data_offset,'zip_16k':None if compressed else data_offset%16384==0})
    return {'apk':str(path),'libraries':results,'runtime_verified':False}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('apk',nargs='+');p.add_argument('--require-16k',action='store_true');args=p.parse_args()
    reports=[inspect(path) for path in args.apk];print(json.dumps(reports,indent=2))
    if args.require_16k and any(not lib['elf_16k'] or lib['zip_16k'] is False for report in reports for lib in report['libraries']): raise SystemExit(1)
