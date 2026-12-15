// Undo granularity: typing into one field is one step, not one step per letter.
/** Window during which edits in the same text field are merged into a single undo step. */
export const MERGE_MS=1500;

/**
 * Decides whether an edit joins the previous undo step.
 * {@code last}: {field, time} of the previous edit; {@code field}: the text field being typed in (or null).
 * Returns {merge, last} where {@code last} is the state to remember for the next edit.
 */
export function undoStep(last,field,time){
  const merge=!!field&&last?.field===field&&time-last.time<MERGE_MS;
  return {merge,last:{field,time}};
}

/** The text field the user is typing in right now, if any (not checkboxes, colours or selects). */
export function typingField(el){
  if(!el)return null;
  if(el.tagName==='TEXTAREA')return el;
  if(el.tagName==='INPUT'&&!['checkbox','radio','color','range','button','file'].includes(el.type))return el;
  return null;
}
