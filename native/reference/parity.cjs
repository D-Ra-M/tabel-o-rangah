'use strict';
// Each line contains a table and the complete ordered result from the frozen 3.7 engine.
const fs = require('node:fs');
const crypto = require('node:crypto');
const path = require.resolve('../../assets/js/logic.js');
const digest = crypto.createHash('sha256').update(fs.readFileSync(path)).digest('hex');
if (digest !== 'b1b2d3297c0777a8fdb4aeaec4bd989988d05206e7540e65c93a23ddbcd9fded') {
  throw Error('Reference differs from v3.7');
}
const { rankRows } = require(path);
let state = 370002;
function random(limit) {
  state = (Math.imul(state, 1664525) + 1013904223) >>> 0;
  return Math.floor((state / 4294967296) * limit);
}
const names = ['', 'А', '  ', '\uFEFF', 'Б', '\u001C', '名', '\u00A0'];
const cases = ['', '0', '1', '9999', '00003', ' 4,00 ', '1.0'];
function makeRow(rows) {
  const mode = random(10);
  if (mode === 0 && rows.length) return rows[random(rows.length)];
  const name = mode === 1 ? 0 : random(names.length);
  const fields = Array.from({length:7}, () => {
    if (mode <= 2) return '';
    if (mode === 3) return '9999';
    if (mode === 4) return cases[random(cases.length)];
    return String(random(mode <= 7 ? 4 : 10000));
  });
  const [a,b,c,d,e,o,n] = fields;
  return {name:names[name], grades:{5:a,4:b,3:c,2:d,1:e,0:o}, n, wire:[name,...fields].join(':')};
}
let buffer = '';
for (let i=0; i<100000; ++i) {
  const rows = [];
  const size = i % 10000 === 0 ? 1000 : random(17);
  for (let j=0; j<size; ++j) rows.push(makeRow(rows));
  const result = rankRows(rows).map(r=>[r.index,r.place,r.medal,+r.empty,r.count,r.score].join(':'));
  buffer += rows.map(r=>r.wire).join('|') + '\t' + result.join('|') + '\n';
  if (buffer.length >= 65536 || i === 99999) {
    fs.writeFileSync(1,buffer);
    buffer = '';
  }
}
