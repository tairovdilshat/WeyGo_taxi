import React,{useState} from 'react'
import {useData,Editor} from './Admin.jsx'
import {chartValues} from './chart.js'
import {downloadReport} from './workbook.js'

const day=(offset=0)=>new Date(Date.now()+6*3600000-offset*86400000).toISOString().slice(0,10)
const money=n=>n.toLocaleString('ru-RU')+' сом'

function Bars({title,values}){
 const high=Math.max(...values.map(v=>v[1]),1)
 const [focus,set]=useState(null)
 const item=focus!=null && values[focus]
 return <section className="admin-panel"><div className="desk-line"><h2>{title}</h2><small>{item?item.join(' · '):''}</small></div>
 <div className="desk-bars">{values.map(([date,value],i)=>
  <button key={date} title={date+' · '+value} aria-label={date+' · '+value} onFocus={()=>set(i)} onMouseEnter={()=>set(i)} onClick={()=>set(i)}>
   {values.length<=7 && value<10000 && <em style={{bottom:(value?Math.max(3,90*value/high):0)+'%'}}>{value}</em>}
   <i style={{height:value?Math.max(3,90*value/high)+'%':'1px'}}/></button>)}</div>
 <div className="desk-line"><small>{values[0]?.[0]}</small><small>{values.at(-1)?.[0]}</small></div></section>
}

export default function Reports({home,finance,config}){
 const [range,set]=useState({from:day(6),to:day()})
 const {from,to}=range
 const valid=from && to && from<=to && (Date.parse(to)-Date.parse(from))<=365*86400000
 const {data,notice}=useData(valid?'reports?from='+from+'&to='+to:null,30000)
 const days=data?.days||[]
 const sum=key=>days.reduce((n,v)=>n+v[key],0)
 const gross=sum('revenue'), fee=sum('fee')
 const today=days.at(-1)
 const interval=days.length>31?'по месяцам':'по дням'
 const chart=<Bars title={home?'Заказы за 7 дней':finance?'Оборот '+interval+', сом':'Заказы '+interval}
   values={chartValues(days,finance?'revenue':'orders')}/>
 if(home)return data?<div className="report-pair">{chart}
  <a className="admin-panel turnover" href="/admin/finance"><small>Оборот сегодня</small><strong>{money(today.revenue)}</strong>
  <span>Заказов · {today.orders}</span><span>Завершено поездок · {today.trips}</span><b>Финансы →</b></a></div>:notice
 const metrics=finance?[['Оборот',money(gross)],['Комиссия',money(fee)],['Водителям',money(gross-fee)],['Поездки',sum('trips')]]:
  [['Создано заказов',sum('orders')],['Завершено',sum('trips')],['Из созданных отменено',data?.cancelled],['Час пик',sum('orders')?data.hours.indexOf(Math.max(...data.hours))+':00':'—']]
 return <>
  <div className="desk-filters">
    <select aria-label="Период" value={range.preset??'7'} onChange={e=>{
      const preset=e.target.value
      set(preset?{from:day(Number(preset)-1),to:day(),preset}:{...range,preset})
    }}>
      <option value="1">Сегодня</option><option value="7">7 дней</option><option value="30">30 дней</option><option value="365">Год</option><option value="">Свой период</option>
    </select>
    {['from','to'].map(k=><input key={k} type="date" aria-label={k==='from'?'Начало':'Конец'} value={range[k]} onChange={e=>set({...range,[k]:e.target.value,preset:''})}/>)}
    <button className="primary" disabled={!data || !valid} onClick={()=>downloadReport(data)}>Скачать Excel</button>
  </div>
  {!valid?<p role="alert">Выберите период от 1 до 366 дней.</p>:notice}
  {data && valid && <>
   <div className="metrics">{metrics.map(([label,v])=><div className="admin-panel" key={label}><small>{label}</small><h2>{v}</h2></div>)}</div>
   <p className="hint">Время Бишкека. Заказы учитываются по дате создания, поездки и начисления — по дате завершения.</p>
   <div className="report-pair">{chart}
    {finance?config.data && <Editor config={config.data} reload={config.reload} fee/>:
      <Bars title="Спрос по часам" values={data.hours.map((n,i)=>[i+':00',n])}/>}
   </div>
   <section className="admin-panel"><h2>{finance?'Начисления водителям':'Популярные маршруты'}</h2>
    {!(finance?data.drivers:data.routes).length && <p>За период нет завершённых поездок с данными</p>}
    {finance?data.drivers.map(d=><div className="desk-line" key={d.id}><span>{d.name} · №{d.id}<small>Поездки · {d.trips}</small></span><b>{money(d.amount-d.fee)}</b></div>):
      data.routes.map(r=><div className="desk-line" key={r.name}><span>{r.name}</span><b>{r.count}</b></div>)}
   </section>
  </>}
 </>
}
