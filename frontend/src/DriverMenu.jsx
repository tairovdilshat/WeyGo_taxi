import {Icon,Car,Skeleton} from './RideUI.jsx'
import React, { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { request } from './api.js'
import { km, fares, weekIncome } from './motion.js'

const pages=['Профиль','Кошелёк','История заказов','Настройки']
const money=value=>value.toLocaleString('ru-RU')+' сом'

function Week({history}){
  const [selected,setSelected]=useState(6)
  const days=weekIncome(history)
  const high=Math.max(1,...days.map(d=>d.sum))
  return <section className="income-week">
    <h3>Последние 7 дней</h3>
    <div className="income-chart">{days.map(({date,day,sum},i)=>
      <button key={date} aria-pressed={i===selected} aria-label={date+' · '+money(sum)} onClick={()=>setSelected(i)}>
        <i style={{height:4+56*sum/high}}/>{day}
      </button>)}</div>
    <div aria-live="polite"><span>{selected===6?'Сегодня':days[selected].date.split('-').reverse().join('.')}</span>
      <strong>{money(days[selected].sum)}</strong></div>
  </section>
}

export function usePreferences(){
  const key='weygo.preferences.'+document.querySelector('meta[name="account-id"]').content
  const [prefs,set]=useState(()=>{
    try{return {notify:true,auto:false,...JSON.parse(localStorage.getItem(key))}}
    catch{return {notify:true,auto:false}}
  })
  return [prefs,name=>{
    const updated={...prefs,[name]:!prefs[name]}
    set(updated)
    try{localStorage.setItem(key,JSON.stringify(updated))}catch{/* Private browsing */}
  }]
}

export default function DriverMenu({online,done,prefs,toggle}){
  const dialog=useRef(null)
  const [page,setPage]=useState('Меню')
  const [account,setAccount]=useState(null)
  const [error,setError]=useState('')
  const [reload,setReload]=useState(0)
  useEffect(()=>{
    if(online==null)return
    const control=new AbortController()
    request('driver/rides/account','GET',undefined,control.signal).then(data=>{
      if(!control.signal.aborted){setAccount(data);setError('')}
    }).catch(e=>{if(!control.signal.aborted)setError(e.message)})
    return ()=>control.abort()
  },[online,done?.id,reload])
  const wallet=page==='Кошелёк'
  function open(target){
    setPage(target)
    setReload(v=>v+1)
    dialog.current.showModal()
  }
  return <>
    {createPortal(<button className="earnings" onClick={()=>open('Кошелёк')}>
      <strong>{account?money(account.shiftIncome):'Смена'}</strong>
      <small>Поездок за смену · {account?.count??'—'}</small>
    </button>,document.getElementById('driver-summary'))}
    {createPortal(<button className="hamburger" aria-label="Меню водителя" onClick={()=>open('Меню')}><Icon name="menu"/></button>,
      document.getElementById('driver-menu'))}
    <dialog ref={dialog} className="driver-drawer" aria-label="Меню водителя"
      onClick={e=>{if(e.target===dialog.current)dialog.current.close()}}>
      <div key={page} className="drawer-view">
        <div className="drawer-header">
          {page!=='Меню' && <button aria-label="Назад" onClick={()=>setPage('Меню')}>←</button>}
          <h2>{page}</h2><button aria-label="Закрыть" onClick={()=>dialog.current.close()}>×</button>
        </div>
        {error && <p role="alert">{error}</p>}
        {page==='Меню' && <>
          {account?<div className="account-name"><strong>{account.name}</strong><small>{account.car}</small></div>:!error && <Skeleton compact/>}
          <nav>{pages.map((name,i)=><button key={name} onClick={()=>setPage(name)}><Icon name={['person','wallet','clock','settings'][i]}/>{name}<span>›</span></button>)}</nav>
          <button className="primary" onClick={()=>document.getElementById('logout').requestSubmit()}>Выйти</button>
        </>}
        {!account && !error && page!=='Меню' && page!=='Настройки' && <Skeleton/>}
        {page==='Профиль' && account && <>
          <div className="driver-profile"><Car hero/><h3>{account.name}</h3><p>{account.car}</p><strong>{account.plate}</strong></div>
        </>}
        {(wallet || page==='История заказов') && account && <>
          {wallet && <><div className="balance">За смену<strong>{money(account.shiftIncome)}</strong>
            Всего · {money(account.totalIncome)}</div><Week history={account.history}/><h3>Начисления</h3></>}
          {!account.history.length && <p>Завершённых поездок пока нет.</p>}
          {account.history.map(item=><article className="statement" key={item.id}>
            <small>№{item.id} · {item.completedAt?new Date(item.completedAt).toLocaleString('ru-RU'):'Завершено'}</small>
            <strong>{wallet?'+ ':''}{money(wallet ? item.net : item.price)}</strong>
            <p>{item.pickup} → {item.destination}</p>
            {!wallet && <small>{fares[item.tariff]} · {km(item.meters)} · {Math.max(1,Math.ceil((item.elapsedSeconds||item.seconds)/60))} мин</small>}
          </article>)}
        </>}
        {page==='Настройки' && [['notify','Оповещать о новых заказах'],['auto','Автоматически искать следующий заказ']].map(([key,title])=>
          <label className="pref" key={key}>{title}<input type="checkbox" checked={prefs[key]} onChange={()=>toggle(key)}/></label>)}
      </div>
    </dialog>
  </>
}
