const entry=(label,answer,sourceIds,supplements)=>Object.freeze({label,answer,sourceIds:Object.freeze(sourceIds),supplements:Object.freeze(supplements)});
const A="FIT-ACSM-2026", W="FIT-WHO-2020";
const TOPICS=new Map([
 ["rir",entry("Wiederholungen in Reserve (RIR)","RIR schätzt, wie viele technisch saubere Wiederholungen am Satzende noch möglich wären. Die Einschätzung ist subjektiv und wird mit Übung verlässlicher.",["FIT-RIR-2024"],["RIR ist eine Schätzung, kein objektiver Messwert.","Entscheidend ist, wie viele saubere Wiederholungen noch möglich gewesen wären."])],
 ["rpe",entry("subjektive Belastung (RPE)","RPE beschreibt, wie anstrengend eine Belastung subjektiv empfunden wird. Es ergänzt Trainingsdaten, ersetzt aber keine objektive Messung.",["FIT-RPE-REVIEW"],["RPE erfasst die empfundene Anstrengung.","Die empfundene Anstrengung ergänzt gemessene Trainingsdaten."])],
 ["hypertrophy",entry("Muskelwachstum","Hypertrophie bedeutet Muskelwachstum. Regelmäßiges progressives Krafttraining ist die Grundlage. Steigere die Trainingsanforderungen im Verlauf passend, etwa über mehr Wiederholungen oder eine passende höhere Last. Mehr passende Arbeitssätze können das Wachstum fördern, aber der ideale Umfang ist individuell. Wie schnell Muskeln wachsen, unterscheidet sich von Person zu Person.",[A],["Muskelwachstum ist individuell und braucht regelmäßige Trainingsreize.","Mehr ist nicht automatisch besser; die passende Trainingssteigerung zählt."])],
 ["volume",entry("Trainingsvolumen","Trainingsvolumen beschreibt den Trainingsumfang. Mehr passende Arbeitssätze können Muskelwachstum fördern, aber der ideale Umfang ist individuell. Die App zählt bestätigte Sätze und erfasst bewegte Last getrennt.",[A],["Mehr passende Arbeitssätze können das Muskelwachstum fördern.","Der passende Trainingsumfang ist individuell."])],
 ["progression",entry("progressive Belastungssteigerung","Progression heißt, Anforderungen im Verlauf passend zu erhöhen. Eine Veränderung kann Wiederholungen, Last oder Umfang betreffen. Erhöhe nicht automatisch aufgrund eines einzelnen Trainings.",[A],["Progression bedeutet, Trainingsanforderungen über die Zeit passend zu erhöhen.","Eine einzelne Einheit ist kein ausreichender Grund für eine automatische Steigerung."])],
 ["frequency",entry("Trainingshäufigkeit","Trainingsfrequenz beschreibt, wie oft eine Muskelgruppe oder Übung trainiert wird. Regelmäßigkeit ist wichtig; Verteilung und individuelle Erholung beeinflussen, welcher Rhythmus praktikabel ist.",[A,W],["Ein praktikabler Trainingsrhythmus berücksichtigt auch die individuelle Erholung.","Regelmäßigkeit und passende Verteilung des Trainings sind wichtig."])],
 ["warmup",entry("Aufwärmen","Ein geeignetes Aufwärmen kann die anschließende Leistung verbessern. Beginne kontrolliert und passe die Vorbereitung an die Übung an. Es ist keine Garantie gegen Verletzungen.",["FIT-WARM-2010"],["Geeignetes Aufwärmen kann die folgende Leistung verbessern.","Passe das Aufwärmen an die folgende Belastung an."])],
 ["rests",entry("Satzpause","Satzpausen geben dir Zeit vor der nächsten Belastung. Forschung zeigt keine einzige für alle optimale Dauer; Tempo, Anstrengung und Ziel spielen eine Rolle.",["FIT-REST-2024"],["Die passende Satzpause hängt auch von Anstrengung und Ziel ab.","Es gibt keine einzige für alle optimale Satzpause."])],
 ["cardio",entry("Ausdauertraining","Ausdaueraktivitäten wie Gehen oder Radfahren unterstützen allgemeine Fitness und Gesundheit. Kraft- und Ausdauertraining erfüllen unterschiedliche, sich ergänzende Ziele.",[W],["Kraft- und Ausdauertraining können sich sinnvoll ergänzen.","Gehen und Radfahren sind Beispiele für Ausdaueraktivitäten."])],
 ["strength",entry("Krafttraining","Krafttraining nutzt Widerstand, um Kraft und Muskelgröße durch regelmäßige Belastung zu entwickeln. Unterschiedliche Geräte und Trainingsformen können wirksam sein.",[A],["Krafttraining nutzt Widerstand, um Kraft und Muskulatur zu entwickeln.","Unterschiedliche Trainingsformen können wirksam sein."])],
]);
export const topicFor=key=>typeof key==="string"?TOPICS.get(key)??null:null;
export const topicKeys=()=>Array.from(TOPICS.keys());
export function acceptedSupplement(key,text){
  const t=topicFor(key);
  if(!t||typeof text!=="string"||text.length>300)return null;
  const normalized=text.trim();
  // Semantic gate restricted to known editorial paraphrases; lexical filter is insufficient.
  return t.supplements.includes(normalized)?normalized:null;
}
export function applicationAnswer(key,supplement){
  const t=topicFor(key); if(!t)return null;
  const safe=acceptedSupplement(key,supplement);
  return safe?{answer:t.answer,sourceIds:[...t.sourceIds],supplement:safe,source:"curated",supplementSource:"cloud-model-selected"}:null;
}
