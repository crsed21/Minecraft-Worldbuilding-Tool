// Transient canvas state. Measurements belong to React Flow, never to the package.
export function updateNodeView(previous, changes) {
  let next=previous;
  for(const change of changes){
    const old=next[change.id]||{};let patch;
    if(change.type==='dimensions'&&change.dimensions){
      const {width,height}=change.dimensions;
      if(old.measured?.width===width&&old.measured?.height===height)continue;
      patch={measured:{width,height}};
    }else if(change.type==='position'){
      patch={};
      if(change.position&&(old.position?.x!==change.position.x||old.position?.y!==change.position.y))patch.position={...change.position};
      if(typeof change.dragging==='boolean'&&change.dragging!==old.dragging)patch.dragging=change.dragging;
      if(!Object.keys(patch).length)continue;
    }else continue;
    if(next===previous)next={...previous};
    next[change.id]={...old,...patch};
  }
  return next;
}

export function clearDragPositions(view){
  return Object.fromEntries(Object.entries(view).map(([id,state])=>[id,{...(state.measured?{measured:state.measured}:{}),dragging:false}]));
}

export function withNodeView(node,view){
  const state=view[node.id];
  return state?{...node,position:state.position||node.position,measured:state.measured,dragging:state.dragging}:node;
}

export function commitNodePositions(project,npcId,tab,nodes){
  const targets=tab==='quests'?project.quests:project.npcs.find(n=>n.id===npcId)?.[tab]?.nodes;
  if(!targets)return;
  for(const moved of nodes){const target=targets.find(n=>n.id===moved.id);if(target)target.position={x:moved.position.x,y:moved.position.y};}
}
