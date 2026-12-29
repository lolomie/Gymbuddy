'use strict';
const {nativePayload}=require('./cloudflare-native');
const {validConversationAnswer}=require('./conversation');
// A narrow private pilot, not general conversational support. Source is the app's fixed FIT-RIR-2024 registry.
const RIR=Object.freeze({
 id:'FIT-RIR-2024',doi:'10.1177/00315125241241785',
 answers:Object.freeze([
  'RIR schätzt, wie viele Wiederholungen am Satzende noch möglich wären.',
  'RIR beschreibt die subjektiv geschätzte Anzahl weiterer möglicher Wiederholungen am Satzende.',
  'Mit RIR schätzt du, wie viele weitere Wiederholungen am Ende eines Krafttrainingssatzes möglich wären.'
 ])
});
const exactRir=/^(?:was bedeutet rir(?: beim krafttraining)?|was ist rir|erkläre rir)[?.!]?$/iu;
function selectGroundedIntent(body){
 return body.facts===null&&typeof body.question==='string'&&exactRir.test(body.question)?RIR:null;
}
function groundedPayload(intent,style){
 if(intent!==RIR)throw Error('unknown_intent');
 return nativePayload([
  {role:'system',content:'Wähle die passendste der vorgegebenen, belegten deutschen Erklärungen für einen freundlichen Trainingscoach. Stil: '+style+'. Gib exakt eine der Zeilen unverändert zurück, ohne zusätzliche Wörter, Zahlen, Anführungszeichen, Markdown, Links oder Begründung.'},
  {role:'user',content:intent.answers.join('\n')}
 ],0.15);
}
function groundedAnswer(answer,intent){
 if(intent!==RIR||!validConversationAnswer(answer,null)||!intent.answers.includes(answer.trim()))return null;
 return answer.trim()+'\nQuelle: Bastos, Machado und Teixeira (FIT-RIR-2024).';
}
module.exports={selectGroundedIntent,groundedPayload,groundedAnswer};
