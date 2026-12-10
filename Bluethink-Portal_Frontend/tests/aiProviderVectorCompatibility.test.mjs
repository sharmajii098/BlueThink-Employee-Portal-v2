import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { safeAiChatError } from "../src/utils/aiSafeError.ts";

const cases = [
    [502,"PROVIDER_CONFIGURATION","administrator"],
    [502,"PROVIDER_INVALID_RESPONSE","invalid response"],
    [502,"PROVIDER_CONNECTION","connection failed"],
    [503,"PROVIDER_RATE_LIMIT","rate limited"],
    [503,"PROVIDER_UNAVAILABLE","temporarily unavailable"],
    [503,"PROVIDER_INTERRUPTED","interrupted"],
    [504,"PROVIDER_TIMEOUT","timed out"]
];

for(const [status,code,expected] of cases){
    test(`Safe provider message: ${code}`,()=>{
        assert.ok(safeAiChatError(status,code).includes(expected));
    });
}

test("Provider codes cannot override session expiry",()=>{
    assert.ok(safeAiChatError(401,"PROVIDER_TIMEOUT").includes("session"));
});

test("Provider codes cannot override access denial",()=>{
    assert.ok(safeAiChatError(403,"PROVIDER_RATE_LIMIT").includes("permission"));
});

test("Unknown provider details are not displayed",()=>{
    assert.ok(!safeAiChatError(502,"synthetic-secret").includes("synthetic-secret"));
});

const panel=readFileSync(
    new URL("../src/components/KnowledgePanel.tsx",import.meta.url),
    "utf8"
);

test("Vector rebuild uses confirmed backend route",()=>{
    assert.ok(panel.includes('api.post("/ai/knowledge/vector/reindex",null,{params:{confirmed:true}'));
    assert.ok(!panel.includes('api.post("/ai/knowledge/reindex"'));
});

test("Vector rebuild retains confirmation and role safeguards",()=>{
    assert.ok(panel.includes('role!=="ADMIN"'));
    assert.ok(panel.includes('window.confirm("Rebuild'));
    assert.ok(panel.includes('["mariadb","qdrant"]'));
});

test("Knowledge publication does not display raw server errors",()=>{
    assert.ok(!panel.includes('e?.response?.data?.message'));
});