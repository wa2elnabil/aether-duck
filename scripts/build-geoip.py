#!/usr/bin/env python3
"""Builds app/src/main/assets/geoip-v4.bin from the DB-IP Lite country CSV
(https://github.com/sapics/ip-location-db, CC BY 4.0 by DB-IP.com).

Usage: python3 scripts/build-geoip.py dbip-country-ipv4.csv
Format (big endian): u32 count | 256 x 2-byte country codes | count x u32 range start | count x u8 country index.
Index 0 means "no data"; a range runs until the next start.
"""
import csv, ipaddress, struct, sys

src = sys.argv[1]
rows = []
for start, end, cc in csv.reader(open(src)):
    rows.append((int(ipaddress.IPv4Address(start)), int(ipaddress.IPv4Address(end)), cc))
rows.sort()

codes = [""]
index = {"": 0}
def idx(cc):
    if cc not in index:
        index[cc] = len(codes); codes.append(cc)
    return index[cc]

records = []  # (start, idx)
cursor = 0
for start, end, cc in rows:
    if start > cursor and (not records or records[-1][1] != 0):
        records.append((cursor, 0))
    i = idx(cc)
    if not records or records[-1][1] != i:
        records.append((start, i))
    cursor = end + 1
if cursor <= 0xFFFFFFFF:
    records.append((cursor, 0))
assert len(codes) <= 256

out = bytearray(struct.pack(">I", len(records)))
table = b"".join((c or "??").encode() for c in codes).ljust(512, b"?")
out += table
out += b"".join(struct.pack(">I", s) for s, _ in records)
out += bytes(i for _, i in records)
open("app/src/main/assets/geoip-v4.bin", "wb").write(out)
print(len(records), "records,", len(out), "bytes,", len(codes) - 1, "countries")
