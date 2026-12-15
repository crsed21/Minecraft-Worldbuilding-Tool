import fs from 'node:fs/promises';
import {z} from 'zod';
import {ProjectSchema,demoProject} from '../shared/project.mjs';
await fs.mkdir('examples',{recursive:true});
await fs.writeFile('project.schema.json',JSON.stringify(z.toJSONSchema(ProjectSchema),null,2));
await fs.writeFile('examples/quiet-valley.npcproj',JSON.stringify(demoProject(),null,2));
console.log('Schema and sample project written.');
