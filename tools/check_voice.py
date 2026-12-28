"""Generate the editorial review register from the texts shipped in Kotlin."""
from pathlib import Path
import csv

root = Path(__file__).resolve().parents[1]
src = root / 'app/src/main/java/de/gymos'
def pages(name):
    text = (src / (name + '.kt')).read_text().split('"""')[1]
    return [s.strip().splitlines() for s in text.strip().split('\n\n')]

rows = []
for name in ['Voice','Edition']:
    for i, block in enumerate(pages(name)):
        if name == 'Voice':
            title = 'FIRST START REST PAUSE BACK END RECORD GOAL SAME MONDAY SUNDAY LONG'.split()[i]
        else:
            title = block.pop(0)
        for j, text in enumerate(block):
            if name == 'Voice':
                style = 'Strategist' if j < 5 or j == 10 else 'Mentor'
                long = j >= 10
            else:
                style = ['Beast', 'Strategist', 'Mentor'][j // 5]
                long = j % 5 == 4
            rows.append([f'{name}-{i:02}-{j:02}',title,style,'lang' if long else 'kurz','Struktur geprüft',text])
assert len(rows) == len(set(r[0] for r in rows)) == len(set(r[-1] for r in rows)) == 399
assert sum(r[3]=='lang' for r in rows) == 75
with (root/'docs/impulse-5.0.tsv').open('w',newline='') as f:
    writer = csv.writer(f,delimiter='\t',lineterminator='\n')
    writer.writerow(['ID','Anlass','Stil','Form','Status','Text'])
    writer.writerows(rows)
print('324 kurze und 75 lange Einträge, 399 verschiedene Texte')
