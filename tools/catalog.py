"""GYM.OS 4 original bilingual movement families and compatible equipment."""
import re,hashlib,itertools
from pathlib import Path
src=Path('app/src/main/java/de/gymos/Catalog.kt').read_text()
base=[s.split('|') for s in re.findall(r'"([0-5][^"\n]*\|[^"\n]*)"',src)]
assert sum(map(len,base))==108
known={(e[0],e[1:].lower()) for row in base for e in row}
entries=[]
def family(m,gear,names,variants=""):
    for g,n,v in itertools.product(gear,names.split('|'),variants.split('|')):
        de,en=n.split('/')
        if v:
            a,b=v.split('/')
            de+=' · '+a
            en+=' · '+b
        if (g,de.lower()) in known:continue
        known.add((g,de.lower()))
        key=hashlib.sha256((g+de).encode()).hexdigest()[:14]
        entries.append((key,str(m),g,de,en))
press="Bankdrücken/Bench press|Schrägbankdrücken/Incline bench press|Negativbankdrücken/Decline bench press"
arm="einarmig/single arm|alternierend/alternating|Neutralgriff/neutral grip|mit Pause unten/bottom pause"
grip="weiter Griff/wide grip|Untergriff/underhand|mit Pause unten/bottom pause|aus der Ablage/from pins"
family(0,'02',press,grip)
family(0,'13',press,arm)
family(0,'0132',"Bodendrücken/Floor press|Enges Schrägbankdrücken/Close grip incline press")
family(0,'13',"Fliegende flach/Flat fly|Fliegende schräg/Incline fly|Fliegende negativ/Decline fly","einarmig/unilateral|mit gebeugten Armen/bent arm|mit Pause in Dehnung/stretch pause|alternierend/alternating")
family(0,'3',"Überkreuzziehen von oben/High crossover|Überkreuzziehen von unten/Low crossover|Brustdrücken stehend/Standing chest press|Fliegende auf Brusthöhe/Mid fly","im Ausfallschritt/split stance|einarmig/unilateral|beidseitig kniend/tall kneeling|halbkniend einarmig/single arm half kneeling")
family(0,'4',"Liegestütze/Push up|Liegestütze mit erhöhten Füßen/Decline push up|Liegestütze mit erhöhten Händen/Incline push up|Liegestütze auf Knien/Kneeling push up","breit/wide|versetzte Hände/staggered|auf Griffen/on handles|mit Pause unten/paused|mit Schultertippen/shoulder tap|Plus/plus")
family(0,'4',"Archer-Liegestütze/Archer push up|Ring-Liegestütze/Ring push up|Einarmige Liegestütze/Single arm push up|Liegestütze mit Klatschen/Clap push up|Ring-Dips/Ring dip|Pseudoplanche-Liegestütze/Pseudo planche push up|Sphinx-Liegestütze/Sphinx push up")
row="Rudern sitzend/Seated row|Rudern mit Brustauflage/Chest supported row|Hohes Rudern/High row|Tiefes Rudern/Low row"
family(1,'23',row,"neutral eng/close neutral|weiter Obergriff/wide overhand|Untergriff/underhand|einarmig neutral/single arm neutral|einarmig Obergriff/one arm overhand|Ellbogen breit/elbows out")
family(1,'013',"Rudern vorgebeugt/Bent over row|Rudern auf der Schrägbank/Incline bench row|Rudern auf der Flachbank/Seal row","Untergriff/underhand|weiter Obergriff/wide grip|enger Obergriff/close overhand|mit Haltephase oben/top pause")
family(1,'01',"Pendlay-Rudern/Pendlay row|Rudern im Breitstand/Wide stance row|Rudern bis zur Brust/Row to chest|Rudern mit gestreckten Armen/Kelso row")
family(1,'3',"Latzug kniend/Kneeling pulldown|Latzug sitzend/Seated pulldown|Latzug halb kniend/Half kneeling pulldown|Latzug auf Schrägbank/Incline bench pulldown","breiter Obergriff/wide grip|enger Untergriff/close supinated|einarmig/single arm|Parallelgriff/parallel grip|mit Seil/rope|mit V-Griff/V bar")
family(1,'23',"Überzüge/Pullover|Latzug einarmig/Unilateral pulldown","mit Pause unten/bottom pause|mit Pause oben/top pause")
family(1,'45',"Klimmzüge/Pull ups|Klimmzüge im Untergriff/Chin ups","enger Griff/close grip|breiter Griff/wide grip|mit Pause oben/paused|mit langsamer Absenkung/slow eccentric|Brust zur Stange/chest to bar")
family(1,'45',"Klimmzüge neutral/Neutral grip pull ups|Klimmzüge am Handtuch/Towel pull ups|Schulterblatt-Klimmzüge/Scapular pull ups|Kommando-Klimmzüge/Commando pull ups")
family(1,'4',"Rudern am Schlingentrainer/Suspension row|Australische Klimmzüge/Inverted row|Rudern an Ringen/Ring row","mit erhöhten Füßen/feet elevated|mit gebeugten Knien/knees bent|breiter Griff/wide grip|Untergriff/supinated|einarmig/single arm|mit Pause oben/paused")
family(2,'0123',"Schulterheben/Shrugs")
family(2,'0123',"Schulterheben/Shrugs","mit Pause oben/paused|mit Vorneigung/leaning forward")
family(2,'13',"Schulterheben/Shrugs","einarmig/one arm|sitzend/seated|auf Schrägbank/incline")
family(2,'013',"Schulterdrücken/Shoulder press|Frontheben/Front raise|Aufrechtes Rudern/Upright row","sitzend/seated|stehend mit Pause/standing paused|kniend/kneeling|weiter Griff/wide grip")
family(2,'13',"Seitheben/Lateral raise|Frontheben im Neutralgriff/Neutral front raise|Schulterdrücken im Neutralgriff/Neutral press|Y-Heben/Y raise|Vorgebeugtes Seitheben/Bent over lateral raise","sitzend einarmig/seated single arm|sitzend beidarmig/seated bilateral|stehend einarmig/standing unilateral|kniend beidarmig/tall kneeling|alternierend stehend/standing alternating")
family(2,'13',"Reverse Flys/Reverse fly|Außenrotation/External rotation|Innenrotation/Internal rotation|Seitheben mit gebeugtem Ellbogen/Bent elbow lateral raise","auf der Seite liegend/side lying|auf Schrägbank/incline bench|mit Haltephase/paused")
family(2,'1',"Arnold-Drücken/Arnold press|Cubanisches Drücken/Cuban press|Scott-Drücken/Scott press","sitzend/seated|stehend/standing|einarmig/one arm")
family(2,'3',"Face Pulls/Face pull","sitzend/seated|kniend/kneeling|am hohen Block/high pulley|von unten/low pulley|mit zwei Seilen/double rope")
family(2,'4',"Pike-Liegestütze/Pike push up|Wandhandstand-Liegestütze/Wall handstand push up|Schulterblatt-Liegestütze/Scapular push up|Schultertippen/Shoulder taps")
family(3,'013',"Bizepscurls/Biceps curl|Reverse Curls/Reverse curl|Scottcurls/Preacher curl|Spinnencurls/Spider curl","enger Griff/narrow|weiter Griff/wide|mit Pause bei 90 Grad/paused at 90 degrees|mit langsamer Absenkung/slow eccentric")
family(3,'13',"Hammercurls/Hammer curl|Konzentrationscurls/Concentration curl|Curls mit Supination/Supinating curl|Überkreuzcurls/Cross body curl","stehend einarmig/standing one arm|sitzend einarmig/seated one arm|mit Haltephase oben/top pause")
family(3,'03',"Curls mit SZ-Stange/EZ bar curl|Drag Curls/Drag curl","eng/close|breit/wide|mit Pause oben/top pause")
family(3,'1',"Zottman-Curls/Zottman curl|Schrägbankcurls/Incline curl|Schrägbank-Hammercurls/Incline hammer curl","einarmig/single arm|abwechselnd/alternating|mit Pause oben/top pause")
family(3,'3',"Curls am hohen Block/High cable curl|Curls hinter dem Körper/Bayesian curl|Curls in Rückenlage/Supine curl","einarmig/single arm|beidarmig/bilateral|Hammergriff/hammer grip")
family(4,'013',"Trizepsstrecken in Rückenlage/Lying triceps extension|Trizepsstrecken auf Schrägbank/Incline triceps extension|Trizepsstrecken auf Negativbank/Decline triceps extension|Trizepsstrecken über Kopf stehend/Standing overhead extension|Trizepsstrecken über Kopf sitzend/Seated overhead extension","mit Pause unten/bottom pause|mit langsamer Absenkung/slow eccentric")
family(4,'13',"Kickbacks/Kickback|Trizepsstrecken über Kopf/Overhead extension|Trizepsstrecken liegend/Supine triceps extension","einarmig/unilateral|abwechselnd/alternating|Neutralgriff/neutral grip|mit Pause in Streckung/lockout pause")
family(4,'3',"Trizepsdrücken/Pushdown|Trizepsdrücken kniend/Kneeling pushdown|Trizepsdrücken vorgebeugt/Leaning pushdown","am Seil/rope|SZ-Griff/EZ bar|Untergriff/reverse grip|einarmig Obergriff/single arm overhand|einarmig Untergriff/single arm underhand|V-Griff/V bar")
family(4,'4',"Enge Liegestütze/Close grip push up|Trizepsstrecken am Holm/Bar triceps extension|Bank-Dips/Bench dips","Füße erhöht/elevated feet|Knie gebeugt/bent knees|mit Pause/paused")
print(len(entries)+108)
family(5,'014',"Kniebeugen/Squat|Kniebeugen zur Box/Box squat|Kniebeugen mit erhöhten Fersen/Heel elevated squat","enger Stand/narrow stance|breiter Stand/wide stance|mit Pause unten/bottom pause|mit langsamer Absenkung/slow eccentric|anderthalb Wiederholungen/one and a half reps")
family(5,'0143',"Ausfallschritte rückwärts/Reverse lunge|Ausfallschritte vorwärts/Forward lunge|Statische Ausfallschritte/Split squat|Bulgarische Kniebeugen/Bulgarian split squat|Seitliche Ausfallschritte/Lateral lunge","mit Pause unten/paused|langsames Absenken/slow eccentric|anderthalb Wiederholungen/one and a half reps")
family(5,'014',"Aufsteigen auf die Box/Step up|Seitliches Aufsteigen/Lateral step up|Rückwärtiges Absteigen/Reverse step down","niedrige Stufe/low step|hohe Stufe/high step|mit Kniehub/knee drive")
family(5,'2',"Beinpresse horizontal/Horizontal leg press|Beinpresse 45 Grad/45 degree leg press|Beinpresse vertikal/Vertical leg press|Hackenschmidt/Hack squat|Gürtelkniebeuge/Belt squat","enger Stand/narrow stance|breiter Stand/wide stance|Füße hoch/high foot placement|Füße tief/low foot placement|mit Pause unten/bottom pause")
family(5,'2',"Beinstrecker/Leg extension|Beinpresse/Leg press","einbeinig/unilateral|abwechselnd/alternating|mit Pause oben/top pause")
family(5,'45',"Pistol Squats/Pistol squat|Skater-Kniebeugen/Skater squat|Shrimp Squats/Shrimp squat","zur Box/to box|mit erhöhter Ferse/heel elevated|mit Pause/paused")
family(6,'013',"Rumänisches Kreuzheben/Romanian deadlift|Kreuzheben mit gestreckten Beinen/Stiff leg deadlift","versetzter Stand/staggered stance|mit Pause unten/bottom pause|auf Erhöhung/deficit|langsames Absenken/slow eccentric")
family(6,'13',"Einbeiniges Kreuzheben/Single leg deadlift","Last auf Standbeinseite/ipsilateral|Last auf Gegenseite/contralateral|abgestützt/supported")
family(6,'23',"Beinbeuger stehend/Standing leg curl|Beinbeuger liegend/Prone leg curl|Beinbeuger sitzend/Seated leg curl","einbeinig/unilateral|mit Pause in Beugung/peak hold|mit langsamer Streckung/slow eccentric")
family(6,'4',"Beincurls am Ball/Ball leg curl|Beincurls am Schlingentrainer/Suspension leg curl|Gleitende Beincurls/Sliding leg curl","einbeinig/single leg|beidbeinig exzentrisch/bilateral eccentric|mit gehobener Hüfte/hips elevated")
family(6,'0',"Good Mornings/Good morning|Rumänisches Kreuzheben/Romanian deadlift","breiter Stand/wide stance|enger Stand/narrow stance|von Sicherheitsablagen/from pins")
family(7,'014',"Hip Thrust/Hip thrust|Glute Bridge/Glute bridge","einbeinig/single leg|versetzter Stand/staggered stance|mit Pause oben/top pause|breiter Stand/wide stance|Füße erhöht/feet elevated|anderthalb Wiederholungen/one and a half reps")
family(7,'34',"Hüftstrecken im Vierfüßler/Quadruped hip extension|Hüftstrecken stehend/Standing hip extension|Hüftabduktion in Seitenlage/Side lying hip abduction|Hüftabduktion stehend/Standing hip abduction","gebeugtes Knie/bent knee|gestrecktes Knie/straight knee|mit Pause oben/top pause")
family(7,'014',"Überkreuz-Ausfallschritte/Curtsy lunges|Sumo-Kniebeugen/Sumo squats","mit Pause unten/paused|mit erhöhten Fersen/heels raised|langsames Absenken/slow eccentric")
family(7,'01',"Sumo-Kreuzheben/Sumo deadlift|Kreuzheben/Deadlift","von Blöcken/block pull|mit Pause unterhalb der Knie/paused below knee|von einer Erhöhung/deficit|mit langsamer Absenkung/slow eccentric")
family(8,'0124',"Wadenheben stehend/Standing calf raise|Wadenheben sitzend/Seated calf raise","mit Pause oben/top pause|mit Pause unten/stretch pause|langsames Absenken/slow eccentric|anderthalb Wiederholungen/one and a half reps")
family(8,'124',"Wadenheben einbeinig/Single leg calf raise","auf Stufe/on step|mit gebeugtem Knie/bent knee|mit Pause oben/peak pause|nur Absenken/eccentric only")
family(8,'2',"Wadenpresse horizontal/Horizontal calf press|Wadenpresse schräg/Incline calf press","einbeinig/single leg|mit Pause unten/bottom pause|mit Pause oben/top pause")
family(9,'14',"Crunches/Crunch|Sit-ups/Sit up|Schräge Crunches/Oblique crunch|Rumpfdrehen sitzend/Seated twist","auf Negativbank/decline|auf Flachbank/flat bench|mit Pause oben/peak hold|langsames Absenken/slow eccentric")
family(9,'3',"Holzhacker von oben/High to low chop|Holzhacker von unten/Low to high chop|Rumpfdrehung horizontal/Horizontal rotation|Pallof Press/Pallof press","stehend/standing|halbkniend/half kneeling|kniend/kneeling|im Ausfallschritt/split stance|sitzend/seated")
family(9,'4',"Knieheben hängend/Hanging knee raise|Beinheben hängend/Hanging leg raise|Knieheben im Stütz/Supported knee raise|Beinheben im Stütz/Supported leg raise","mit Drehung/twisting|mit Pause oben/top pause|langsames Absenken/slow eccentric")
family(9,'4',"Käfer/Dead bug|Bergsteiger/Mountain climber|Schulterbrücke mit Marsch/Bridge march|Klappmesser/Jackknife|Seitstütz mit Hüftsenken/Side plank hip dip|Unterarmstütz mit Beinheben/Plank leg lift|Bärenstand mit Schultertippen/Bear shoulder taps|Hüftheben in Rückenlage/Supine hip raise")
skip=['Innenrotation','Rudern mit gestreckten Armen','Trizepsstrecken am Holm · Knie','Schulterbrücke mit Marsch','Überkreuzcurls · mit','Schrägbank-Hammercurls · mit']
entries=[e for e in entries if not any(x in e[3] for x in skip) and not(e[2]=='2' and e[3].startswith(('Bodendrücken','Gürtelkniebeuge · Füße'))) and not(e[2]=='0' and e[3].startswith(('Seitliches Aufsteigen','Rückwärtiges Absteigen','Wadenheben sitzend','Aufsteigen auf die Box · hohe')))]
assert len(set(e[0] for e in entries))==len(entries)
secondary=['Trizeps, Schultern','Bizeps','Trizeps','Unterarme','Schultern','Gesäß','Gesäß','Beinbeuger','Fußmuskulatur','Hüftbeuger']
def support(m,de):
    if de.startswith('Schulterheben'):return 'Unterarme, Rücken'
    if m=='2' and 'drücken' not in de:return 'Oberer Rücken'
    if 'Kreuzheben' in de or 'Good Morning' in de:return 'Rücken, Gesäß' if m!='7' else 'Rücken, Beinbeuger'
    if m=='4' and 'Trizeps' in de:return 'Unterarme'
    return secondary[int(m)]
path=Path('app/src/main/resources')
path.mkdir(exist_ok=True)
(path/'strength.tsv').write_text(''.join('\t'.join(e+(support(e[1],e[3]),))+'\n' for e in entries))
print('v4:',len(entries)+108)
