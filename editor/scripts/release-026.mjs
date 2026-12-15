import fs from 'node:fs/promises';
import {z} from 'zod';
import {ProjectSchema,parseProject,encodePack} from '../shared/project.mjs';
await fs.writeFile('project.schema.json',JSON.stringify(z.toJSONSchema(ProjectSchema),null,2));
const p=parseProject(await fs.readFile('examples/polygon.npcproj','utf8'));
const pack=await encodePack(p);
await fs.writeFile('examples/polygon.npcpack',pack);
await fs.writeFile('../install/config/npcstudio/polygon.npcpack',pack);
console.log('Updated schema and polygon packages without changing IDs');
