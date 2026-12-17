import test from 'node:test'
import assert from 'node:assert/strict'
import {chartValues} from '../src/chart.js'
import {workbook} from '../src/workbook.js'

test('Monthly graph preserves totals across year boundaries',()=>{
 const days=Array.from({length:365},(_,i)=>({date:new Date(Date.UTC(2025,11,10+i)).toISOString().slice(0,10),revenue:5}))
 const bars=chartValues(days,'revenue')
 assert.equal(bars.length,13)
 assert.equal(bars[0][0],'12.25')
 assert.equal(bars.at(-1)[0],'12.26')
 assert.equal(bars.reduce((sum,b)=>sum+b[1],0),1825)
 assert.deepEqual(chartValues(days.slice(0,1),'revenue'),[['10.12',5]])
})
test('Excel export separates gross, fees and driver income and escapes text',()=>{
 const xml=workbook({days:[{date:'2026-12-16',orders:2,trips:1,revenue:300,fee:30}],
  drivers:[{id:1,name:'=1+2 & <test>',amount:300,fee:30,trips:1}],routes:[],hours:[0,2]})
 assert.equal(xml.match(/<Worksheet /g).length,4)
 assert.equal(xml.match(/>270<[/]Data>/g).length,2)
 assert.ok(xml.includes('ss:Type="String">=1+2 &amp; &lt;test&gt;'))
 assert.ok(!xml.includes('ss:Formula'))
})
