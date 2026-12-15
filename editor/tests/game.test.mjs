import test from 'node:test';
import assert from 'node:assert/strict';
import path from 'node:path';
import {packFolder,safeName} from '../shared/game-folder.mjs';
import {undoStep,typingField} from '../shared/history.mjs';

test('the pack folder is found from whatever game folder the user picks',()=>{
  const game=path.join('C:','Games','.minecraft-npcstudio'),packs=path.join(game,'config','npcstudio');
  assert.equal(packFolder(game),packs);
  assert.equal(packFolder(path.join(game,'mods')),packs);
  assert.equal(packFolder(path.join(game,'config')),packs);
  assert.equal(packFolder(packs),packs);
  assert.equal(safeName('Тень: над/Ольховкой?'),'Тень_ над_Ольховкой_');
});

test('letters typed into one field make a single undo step',()=>{
  const name={tagName:'INPUT',type:'text'},text={tagName:'TEXTAREA'};
  let s=undoStep(null,name,1000);assert.equal(s.merge,false);
  s=undoStep(s.last,name,1300);assert.equal(s.merge,true);
  s=undoStep(s.last,name,2600);assert.equal(s.merge,true);          // still typing: window moves on
  s=undoStep(s.last,name,5000);assert.equal(s.merge,false);         // paused → new step
  s=undoStep(s.last,text,5100);assert.equal(s.merge,false);         // other field → new step
  s=undoStep(s.last,null,5200);assert.equal(s.merge,false);         // buttons, drags, selects
  assert.equal(typingField({tagName:'INPUT',type:'checkbox'}),null);
  assert.equal(typingField({tagName:'SELECT'}),null);
  assert.equal(typingField(text),text);
});
