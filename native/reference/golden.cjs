'use strict';
const logic = require('../../assets/js/logic.js');
const assert = require('node:assert/strict');
const rows = [
  {name:'А',grades:{5:1}},
  {name:'Б',grades:{4:1}},
  {name:'В',grades:{5:1},n:1},
  {name:'Г',grades:{3:1,2:1,1:1,0:1}},
  {},
  {name:'Д',grades:{0:1},n:2},
  {name:'Е'}
];
const ranking = logic.rankRows(rows);
assert.deepEqual(ranking.map(x=>[x.index,x.place,x.medal,x.count,x.score]), [
  [0,1,1,1,10],[1,2,2,1,8],[2,2,2,1,8],[3,4,0,3,1],
  [6,5,0,0,0],[5,6,0,0,-5],[4,7,0,0,0]
]);
const boundaries = [
  {grades:{5:9999,4:9999,3:9999}},
  {grades:{2:9999,1:9999,0:9999},n:9999}
];
assert.deepEqual(boundaries.map(logic.calcRow),[{score:229977,count:29997},{score:-59994,count:19998}]);
const counts = ['',0,'1,0',9999,10000,-1,1.5,'NaN'].map(value=>({value,valid:logic.validCount(value)}));
assert.deepEqual(counts.map(x=>x.valid),[true,true,true,true,false,false,false,false]);
console.log(JSON.stringify({rows,ranking,boundaries,results:boundaries.map(logic.calcRow),counts},null,2));
