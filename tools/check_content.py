"""Audit packaged content without network or Android dependencies."""
from pathlib import Path
from collections import Counter
import csv, re, unicodedata, json

root = Path("app/src/main")
def norm(s):
    return " ".join(unicodedata.normalize("NFC",s).casefold().split())

source=(root/"java/de/gymos/Catalog.kt").read_text()
groups=re.findall(r'"([0-5][^"\n]*\|[^"\n]*)"',source)
base=[(f"base-{i}-{j}",str(i),item[0],item[1:]) for i,g in enumerate(groups) for j,item in enumerate(g.split("|"))]
assert len(base)==108
ext=list(csv.reader((root/"resources/strength.tsv").open(),delimiter="\t"))
assert all(len(e)==6 and e[4] and e[5] for e in ext)
all_rows=base+ext
assert all(0<=int(e[1])<10 and 0<=int(e[2])<6 for e in all_rows)
assert len({e[0] for e in all_rows})==len(all_rows)>=1000
assert len({(e[2],norm(e[3])) for e in all_rows})==len(all_rows)
assert {e[2] for e in ext if e[3]=="Schulterheben" and e[4]=="Shrugs"}==set("0123")
print(f"Kraftkatalog · {len(base)} bisherige und {len(ext)} ergänzte Einträge, zusammen {len(all_rows)}")
print("Gleicher normalisierter Name und Gerät · keine Duplikate")
print("Shrugs · Langhantel, Kurzhanteln, Maschine und Kabelzug")
