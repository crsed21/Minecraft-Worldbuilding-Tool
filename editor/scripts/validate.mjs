import fs from 'node:fs/promises';
import {parseProject,decodePack,validateProject} from '../shared/project.mjs';
try{
  const file=process.argv[2];if(!file)throw Error('Usage: node scripts/validate.mjs path/to/project.npcproj');
  const bytes=await fs.readFile(file);const project=file.endsWith('.npcpack')?await decodePack(bytes):parseProject(bytes.toString('utf8'));
  const issues=validateProject(project);for(const issue of issues)console.log(`${issue.severity}: ${issue.message}`);
  const errors=issues.filter(i=>i.severity==='error');console.log(`${errors.length} errors, ${issues.length-errors.length} warnings`);process.exitCode=errors.length?1:0;
}catch(e){console.error(e.message);process.exitCode=1;}
