import fs from 'node:fs/promises';
import {parseProject,encodePack} from '../shared/project.mjs';
try{
  const [input,output]=process.argv.slice(2);if(!input||!output)throw Error('Usage: node scripts/pack.mjs input.npcproj output.npcpack');
  const project=parseProject(await fs.readFile(input,'utf8'));await fs.writeFile(output,await encodePack(project),{flag:'wx'});console.log(`Created ${output}`);
}catch(e){console.error(e.message);process.exitCode=1;}
