import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const layout=readFileSync(new URL('../src/components/AppLayout.tsx',import.meta.url),'utf8');
const roleCss=readFileSync(new URL('../src/styles/v25_3-role-identity.css',import.meta.url),'utf8');
const legacyCss=readFileSync(new URL('../src/styles/v19-distinct-roles.css',import.meta.url),'utf8');
const main=readFileSync(new URL('../src/main.tsx',import.meta.url),'utf8');

test('all roles display the original official BlueThink logo in a reusable branded container',()=>{
 assert.match(layout,/import BlueThinkWordmark from/);
 // 2027 shell: the official logo lives in the fixed top bar, not in the sidebar.
 assert.match(layout,/className="bt-nav-brand"/);
 assert.match(layout,/<BlueThinkWordmark compact \/>/);
 assert.match(readFileSync(new URL('../src/components/BlueThinkWordmark.tsx',import.meta.url),'utf8'), /bluethink-inc-official-master\.png/);
 assert.doesNotMatch(roleCss,/opacity\s*:\s*\.42|width\s*:\s*34px!important|bt-role-official-signature/);
});

test('four distinct role icons stay in the profile badge without an extra sidebar panel',()=>{
 for(const component of ['AdminPanelSettingsRoundedIcon','SupervisorAccountRoundedIcon','Diversity3RoundedIcon','BadgeRoundedIcon']) assert.ok(layout.includes(component),`Missing ${component}`);
 for(const role of ['ADMIN','MANAGER','HR','EMPLOYEE']) assert.match(layout,new RegExp(`${role}: (AdminPanelSettingsRoundedIcon|SupervisorAccountRoundedIcon|Diversity3RoundedIcon|BadgeRoundedIcon)`));
 // 2027 shell: the role badge (with its icon) sits next to the user's name in the top bar.
 assert.match(layout,/className=\{`th-role-badge th-role-\$\{role\.toLowerCase\(\)\} bt-inline-role-badge/);
 assert.match(layout,/<RoleMark fontSize="inherit" aria-hidden="true" \/>/);
 assert.ok(layout.indexOf('<BlueThinkWordmark compact />')<layout.indexOf('th-user th-user-v6'),'The wordmark must come before profile information');
});

test('remove Control Room and equivalent extra sidebar content for every role',()=>{
 assert.doesNotMatch(layout,/bt19-sidebar-context|ROLE_THEME_META|roleMeta|CONTROL ROOM|PEOPLE STUDIO|TEAM DESK|PERSONAL HUB/);
 assert.doesNotMatch(roleCss,/bt19-sidebar-context|bt-role-context-copy|bt-role-marker/);
 assert.doesNotMatch(legacyCss,/bt19-sidebar-context/);
 assert.match(layout,/<BlueThinkWordmark compact \/>/);
 // 2027 shell: no profile panel in the sidebar; the profile is in the top bar only.
 assert.doesNotMatch(layout,/className="th-profile th-profile-v6"/);
 assert.match(layout,/className="th-user th-user-v6"/);
});

test('new role stylesheet is loaded and previous miniature logo stylesheet is not',()=>{
 assert.match(main,/v25_3-role-identity\.css/);
 assert.doesNotMatch(main,/v25_2-role-marks\.css/);
});
