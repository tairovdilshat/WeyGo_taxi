import React, { useState } from 'react'
import { request } from './api.js'
import { surgeCoefficient, timeCoefficient } from './geo.js'
import { sampleFares } from './pricing.js'
import { fares } from './motion.js'
import { Icon } from './RideUI.jsx'

const sources = { DEMO:'Демонстрация', TOMTOM:'TomTom', OSRM:'OSRM', FALLBACK:'По прямой' }
const routes = { DEMO:'По прямой с поправкой на дороги', TOMTOM:'TomTom → OSRM → по прямой', OSRM:'OSRM → по прямой' }
const clock = date => new Date(date).toLocaleTimeString('ru-RU',{timeZone:'Asia/Bishkek'})
const factor = n => '×' + Number(n).toFixed(2).replace('.',',')
const fields = ({manual, trafficLevel, timeFactor, priceMultiplier}) => ({manual,trafficLevel,timeFactor,priceMultiplier})

function Range({label,value,min,max,step=0.01,onChange}) {
  return <label className="scale">
    <span>{label}<strong>{step===1 ? value+' из 10' : factor(value)}</strong></span>
    <input type="range" min={min} max={max} step={step} value={value} onChange={e=>onChange(+e.target.value)}/>
  </label>
}

export function Preview({rates,timeFactor,surge,dirty}){
  if(!rates)return null
  const {seconds,prices}=sampleFares(rates,timeFactor,surge)
  return <section className="fare-preview" aria-live="polite">
    <h3>Пример · 5 км · {Math.ceil(seconds/60)} мин</h3>
    <p className="hint">15 минут без пробок · K_time {factor(timeFactor)} · K_surge {factor(surge)}</p>
    {Object.entries(prices).map(([key,price])=><div className="desk-line" key={key}>
      <span>{fares[key.toUpperCase()]}</span><strong>{price} сом</strong>
    </div>)}
    {dirty && <small>Предпросмотр. Чтобы применить изменения, нажмите «Сохранить».</small>}
  </section>
}

function Rates({current,onSaved,rates}) {
  const [draft,setDraft] = useState(null)
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  const [saved,setSaved] = useState(false)
  const values = draft ?? fields(current)
  const {manual,trafficLevel,timeFactor,priceMultiplier} = values
  const surge = surgeCoefficient(current.demandFactor,manual,priceMultiplier)
  const dirty = Object.keys(values).some(k=>values[k]!==current[k])
  function edit(patch) {
    const next = {...values,...patch}
    setDraft(Object.keys(next).some(k=>next[k]!==current[k]) ? next : null)
    setSaved(false)
    setError('')
  }
  async function submit(e) {
    e.preventDefault()
    if(!dirty || busy)return
    setBusy(true)
    setError('')
    try {
      const updated = await request('admin/settings','PUT',values)
      onSaved(updated)
      setDraft(null)
      setSaved(true)
    } catch(e) {
      setError(e.status===400?'Проверьте уровни и коэффициенты.':e.message)
    } finally { setBusy(false) }
  }
  return <form className="admin-panel rates" onSubmit={submit}>
    <h2><Icon name="settings"/>Расчёт поездки</h2>
    <fieldset disabled={busy}>
      <div className="modes" role="group" aria-label="Режим расчёта">
        {[false,true].map(value=><button key={String(value)} type="button" aria-pressed={manual===value}
          onClick={()=>edit({manual:value})}>{value?'Ручной':'Автоматический'}</button>)}
      </div>
      <p className="hint">{manual?'Демонстрация без внешних сервисов. Время зависит от K_time.':
        'Для OSRM применяем K_time. TomTom уже учитывает трафик. Для ручной демонстрации выберите «Ручной».'}</p>
      <Range label="Пробки" min={1} max={10} step={1} value={trafficLevel}
        onChange={level=>edit({trafficLevel:level,timeFactor:Number(timeCoefficient(level))})}/>
      <Range label="Время · K_time" min={1} max={1.9} value={timeFactor} onChange={timeFactor=>edit({timeFactor})}/>
      <p className="hint">Пробки меняют время и стоимость минут. Если минута стоит 0 сом, цена от пробок не изменится.</p>
      <div className="demand">
        <span>Спрос по заказам <b>{factor(current.demandFactor)}</b></span>
        {manual && <Range label="Ручной множитель" min={1} max={3} value={priceMultiplier}
          onChange={priceMultiplier=>edit({priceMultiplier})}/>}
        <span>Итог · K_surge <strong>{factor(surge)}</strong></span>
        <details><summary>Как считается спрос</summary>
          <p>Сейчас активных заказов — {current.activeOrders}, свободных водителей — {current.freeDrivers}.
          До одного заказа на водителя действует ×1. За каждый дополнительный заказ на водителя прибавляется 0,25 до ×2,50.
          Если есть заказы и нет свободных водителей, действует ×2,50. В ручном режиме применяем дополнительный множитель. Итог не выше ×3.</p>
        </details>
      </div>
      <Preview rates={rates} timeFactor={timeFactor} surge={surge} dirty={dirty}/>
      <button className="primary" disabled={!dirty}>{busy?'Сохраняем…':'Сохранить настройки'}</button>
      {dirty && <button type="button" className="discard" onClick={()=>{setDraft(null);setError('')}}>Сбросить изменения</button>}
    </fieldset>
    {error ? <p role="alert">{error}</p> : saved && <p role="status">Сохранено. Открытые расчёты пассажиров обновятся автоматически.</p>}
  </form>
}


export function Traffic({data,reload,rates}) {
  const {settings:s,lastCalculation:last}=data
  return <div className="admin-grid">
    <Rates rates={rates} current={s} onSaved={reload}/>
    <div className="admin-stream">
      <section className="applied">
        <div><small>Действующий режим</small><h2>{s.manual?'Ручной':'Автоматический'}</h2></div>
        <div><small>K_surge</small><strong>{factor(s.surge)}</strong></div>
        <p>{s.manual?routes.DEMO:routes[data.automaticSource]} · Пробки {s.trafficLevel} из 10 · K_time {factor(s.timeFactor)}</p>
      </section>
      {last && <section className="admin-panel">
        <h2>Последний расчёт пассажира</h2>
        {data.lastOutdated && <p role="status">По прежним настройкам. Ждём новый расчёт.</p>}
        <p>{clock(last.at)} · {sources[last.source]} · {Math.ceil(last.seconds/60)} мин</p>
        <p>{last.source==='TOMTOM'?'Трафик TomTom':'Пробки '+last.trafficLevel+' из 10'} · K_time {factor(last.timeFactor)} · K_surge {factor(last.surge)}</p>
        {Object.entries(last.fares||{}).map(([id,price])=><div key={id} className="desk-line"><span>{fares[id]}</span><strong>{price} сом</strong></div>)}
      </section>}
      <section className="admin-panel"><h2>Спрос сейчас</h2><p>Активных заказов · {s.activeOrders}</p>
        <p>Свободных водителей · {s.freeDrivers}</p><p>Коэффициент спроса · {factor(s.demandFactor)}</p></section>
    </div>
  </div>
}
