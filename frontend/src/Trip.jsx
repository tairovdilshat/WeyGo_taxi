import React, { useEffect, useMemo, useRef, useState } from 'react'
import CityMap from './CityMap.jsx'
import LiveRide from './LiveRide.jsx'
import Address from './Address.jsx'
import { request } from './api.js'
import { currentPosition, reverseAddress, waypoint } from './geo.js'

import {fares as tariffs} from './motion.js'
import {enableSound} from './Channel.jsx'
import PassengerMenu,{Payment,paymentName} from './PassengerMenu.jsx'
import {Icon,SheetHandle,Car,Skeleton} from './RideUI.jsx'

const popular = [
  {label:'ЦУМ',lat:42.8761,lon:74.6153},
  {label:'Площадь Ала-Тоо',lat:42.8747,lon:74.6040},
  {label:'Ошский рынок',lat:42.8756,lon:74.5696}
]
const exact = p => Number.isFinite(p?.lat) && Number.isFinite(p?.lon)
const coords = ({ lat, lon }) => ({ lat, lon })
const approximate = result => ['DEMO', 'FALLBACK'].includes(result?.source)

function useAddress(point, resolve) {
  useEffect(() => {
    if (!point?.pending) return
    const controller = new AbortController()
    reverseAddress(point, controller.signal).then(label => {
      if (!controller.signal.aborted) resolve(point, label)
    }).catch(() => {
      if (!controller.signal.aborted) resolve(point, waypoint(point.lat, point.lon).label)
    })
    return () => controller.abort()
  }, [point])
}

export default function Trip() {
  const [points, setPoints] = useState([null, null])
  const [account,setAccount]=useState(null)
  const [override,setOverride]=useState(null)
  const payment=override || account?.payment || 'CASH'
  function saved(next){
    if(next.payment!==account?.payment)setOverride(null)
    setAccount(next)
  }
  useEffect(()=>{
    const c=new AbortController()
    request('client/account','GET',undefined,c.signal)
      .then(data=>{if(!c.signal.aborted)setAccount(prev=>prev||data)}).catch(()=>{})
    return ()=>c.abort()
  },[])
  const [recent,setRecent] = useState([])
  const [active, setActive] = useState(0)
  const [revised,setRevised]=useState(false)
  const [result, setResult] = useState(null)
  const [tariff, setTariff] = useState('ECONOMY')
  const [error, setError] = useState('')
  const [locating, setLocating] = useState(false)
  const [loading, setLoading] = useState(false)
  const [booking, setBooking] = useState(false)
  const [receipt, setReceipt] = useState(null)
  const [collapsed, setCollapsed] = useState(false)
  const [retry, setRetry] = useState(0)
  const locationRequest = useRef(0)
  const sending = useRef(false)
  const [editing,setEditing] = useState(false)
  const [reviewRoute,setReviewRoute] = useState(false)
  const fields = useRef(null)
  const [restoring,setRestoring] = useState(true)
  useEffect(() => {
    const controller = new AbortController()
    request('client/rides/current','GET',undefined,controller.signal).then(state => {
      if (state?.ride && !controller.signal.aborted) setReceipt(state.ride)
    }).catch(e => { if (!controller.signal.aborted) setError(e.message) })
      .finally(() => { if (!controller.signal.aborted) setRestoring(false) })
    return () => controller.abort()
  }, [])
  useEffect(()=>{
    if(receipt)return
    const controller=new AbortController()
    request('client/recent','GET',undefined,controller.signal).then(data=>{
      if(!controller.signal.aborted) setRecent(data)
    }).catch(()=>{})
    return ()=>controller.abort()
  },[receipt])
  const locked = booking || restoring || Boolean(receipt)
  const [a, b] = points
  const positions = useMemo(() => [a,b].map(p => exact(p) ? { ...coords(p), accuracy: p.accuracy } : null),
    [a?.lat, a?.lon, a?.accuracy, b?.lat, b?.lon, b?.accuracy])
  const ready = positions.every(Boolean)
  const addressing = points.some(p => p?.pending)
  const price = result?.fares[tariff]
  const resolve = (point, label) => setPoints(prev => prev.map(p => p === point ? { ...p, label, pending: false } : p))
  useAddress(a, resolve)
  useAddress(b, resolve)

  useEffect(() => {
    if (!ready || receipt) return
    const controller = new AbortController()
    const { signal } = controller
    setError('')
    setLoading(true)
    const timer = setTimeout(async () => {
      try {
        const [from, to] = positions.map(coords)
        const quote = await request('routes/estimate', 'POST', { from, to, allowOsrm: true }, signal)
        if (!signal.aborted) setResult(quote)
      } catch (e) {
        if (!signal.aborted) setError(e.message)
      } finally { if (!signal.aborted) setLoading(false) }
    }, 250)
    return () => { clearTimeout(timer); controller.abort() }
  }, [positions, retry, receipt])

  // Check a small revision token, not the map provider, while the passenger compares fares.
  useEffect(()=>{
    if(!result?.pricingRevision || locked)return
    const controller=new AbortController()
    let checking=false
    async function check(){
      if(checking || document.hidden || sending.current)return
      checking=true
      try{
        const next=await request('client/pricing/revision','GET',undefined,controller.signal)
        if(!controller.signal.aborted && !sending.current && next.pricingRevision!==result.pricingRevision){
          setResult(null)
          setRevised(true)
          setRetry(n=>n+1)
        }
      }catch{
        // Retry at the next tick. Booking independently verifies the quote on the server.
      }finally{checking=false}
    }
    const timer=setInterval(check,3000)
    document.addEventListener('visibilitychange',check)
    return ()=>{
      controller.abort()
      clearInterval(timer)
      document.removeEventListener('visibilitychange',check)
    }
  },[result,locked])

  function change(next, focus) {
    if (locked) return
    setReviewRoute(false)
    setRevised(false)
    locationRequest.current++
    setLocating(false)
    setLoading(false)
    setResult(null)
    setError('')
    setPoints(next)
    setActive(focus)
    if (next.every(exact)) setRetry(v => v + 1)
  }
  function edit(index, point) {
    const next = points.slice()
    next[index] = point
    change(next, index)
  }
  function choose(index, point) {
    const next = points.slice()
    next[index] = point
    change(next, 1 - index)
  }
  async function locate() {
    const id = ++locationRequest.current
    setLocating(true)
    setError('')
    try {
      const position = await currentPosition(navigator.geolocation)
      if (id === locationRequest.current) choose(0, { ...position, pending: true })
    } catch (e) {
      if (id === locationRequest.current) setError(e.message)
    } finally { if (id === locationRequest.current) setLocating(false) }
  }
  async function order() {
    if (!result || sending.current || locked || addressing || locating) return
    enableSound()
    sending.current = true
    setBooking(true)
    setError('')
    try {
      const saved = await request('client/rides','POST', {
        quoteId: result.quoteId, from: coords(a), to: coords(b),
        pickupAddress: a.label, destinationAddress: b.label, tariff,
        distanceMeters: result.route.distanceMeters, durationSeconds: result.route.travelTimeInSeconds,
        priceSom: price, payment
      })
      setReceipt({ ...saved, payment, from:coords(a), to:coords(b), pickup:a.label, destination:b.label })
      setTariff(saved.tariff)
      setCollapsed(false)
    } catch (e) {
      if (e.status === 409) {
        setResult(null)
        const existing = await request('client/rides/current').catch(() => null)
        if (existing?.ride) { setReceipt(existing.ride); return }
        setRevised(true)
        setRetry(n=>n+1)
        return
      }
      setError(e.message)
    } finally { sending.current = false; setBooking(false) }
  }
  function reset() {
    setOverride(null)
    setRevised(false)
    setEditing(false)
    setReviewRoute(false)
    setReceipt(null)
    setResult(null)
    setPoints([null, null])
    setActive(0)
    setError('')
    setTariff('ECONOMY')
    setCollapsed(false)
  }
  const canRetry = ready && !loading && !result && Boolean(error)
  const hint = locating ? 'Определяем местоположение…' : loading ? 'Рассчитываем поездку…' :
    addressing ? 'Уточняем адрес…' : 'Укажите точку ' + (active === 0 ? 'А' : 'Б') + ' на карте'
  if (receipt) return <><PassengerMenu account={account} saved={saved}/><LiveRide initial={receipt} quote={result} reset={reset}/></>
  const action = booking ? 'Оформляем…' : canRetry ? 'Пересчитать поездку' :
    'Заказать за ' + price + ' сом'

  const home = !editing && !points.some(Boolean)
  const target = home ? 1 : active
  const places = [...recent,...popular].filter((p,i,all)=>all.findIndex(q=>q.label===p.label)===i)
  function search(i){
    setEditing(true)
    setCollapsed(false)
    setActive(i)
    requestAnimationFrame(()=>fields.current?.querySelectorAll('input')[i]?.focus())
  }
  function selectMap(i){
    setActive(i)
    setEditing(true)
    if(matchMedia('(max-width:768px)').matches)setCollapsed(true)
  }

  return <div className={'trip booking' + (collapsed ? ' folded' : '')}>
    <PassengerMenu account={account} saved={saved} points={points} repeat={!locked && (r=>{
      change([{...r.from,label:r.pickup},{...r.to,label:r.destination}],0)
      setEditing(true)
      setCollapsed(false)
      setTariff(tariffs[r.tariff]?r.tariff:'ECONOMY')
    })}/>
    <section className="planner" aria-label="Оформление поездки">
      <SheetHandle fold={collapsed} setFold={setCollapsed}/>
      {restoring ? <Skeleton label="Загружаем поездку"/> : <div className="trip-fields">
        {home ? <div className="welcome">
          <div className="welcome-title">
            <div><small><Icon name="pin" size={15}/>Бишкек</small><h1>Ваша поездка</h1></div>
            <Car hero type="BUSINESS"/>
          </div>
          <button className="destination" disabled={locked} onClick={()=>search(1)}>
            <Icon name="search" size={23}/>Куда едем?<Icon name="arrow"/>
          </button>
          <div className="place-actions">
            <button disabled={locked || locating} onClick={locate}><Icon name="gps" size={17}/>Забрать меня</button>
            <button disabled={locked} onClick={()=>selectMap(0)}><Icon name="pin" size={17}/>На карте</button>
          </div>
        </div> : <>
          <div className="step-title">
            <button disabled={locked} aria-label="Назад" onClick={()=>{
              if(result && !reviewRoute){setReviewRoute(true);return}
              change([null,null],0);setEditing(false)
            }}><Icon name="back"/></button>
            <h1>{result && !reviewRoute?'Выберите тариф':'Маршрут'}</h1>
          </div>
          <div className="waypoints" ref={fields}>
            {points.map((point,i)=><Address key={i} index={i} point={point} active={i===active} disabled={locked}
              activate={setActive} edit={edit} choose={choose}/>)}
            <button className="swap" aria-label="Поменять точки местами" disabled={locked || !points.some(Boolean)}
              onClick={()=>change([b,a],1-active)}><Icon name="swap"/></button>
          </div>
          {!ready && <div className="place-actions">
            <button disabled={locked || locating} onClick={locate}><Icon name="gps" size={17}/>Моё место</button>
            <button disabled={locked} onClick={()=>selectMap(active)}><Icon name="pin" size={17}/>{active?'Б':'А'} на карте</button>
          </div>}
        </>}
        {!ready && (account?.home || account?.work) && <div className="place-actions favorites">
          {['home','work'].map((key,i)=>account[key] && <button key={key} disabled={locked}
            title={account[key].label} onClick={()=>choose(target,account[key])}>
            <Icon name={key} size={20}/><span>{i?'Работа':'Дом'}<small>{account[key].label}</small></span></button>)}
        </div>}
        {!ready && <div className="places">
          <h2>{recent.length?'Недавние и популярные':'Популярные места'}</h2>
          {places.map(p=><button key={p.label} disabled={locked} onClick={()=>choose(target,p)}>
            <span><Icon name={recent.includes(p)?'clock':'pin'} size={19}/></span>
            <b>{p.label}</b><Icon name="arrow" size={17}/>
          </button>)}
        </div>}
        {result && !reviewRoute && <fieldset className="tariffs" disabled={booking} aria-label="Тариф">
          <div className="tariff-options">
            {Object.entries(tariffs).map(([id,name])=><label key={id}>
              <input type="radio" name="tariff" checked={tariff===id} onChange={()=>setTariff(id)}/>
              <span><Car type={id}/><i><Icon name="check" size={12}/></i>{name}<strong>{result.fares[id]} сом</strong></span>
            </label>)}
          </div>
          <Payment value={payment} disabled={locked} onChange={setOverride}/>
        </fieldset>}
        {loading && !result && <Skeleton compact label="Рассчитываем тарифы"/>}
      </div>}
      <div className="checkout">
        {error && <p className="error" role="alert">{error}</p>}
        {result && <p className="hint" role="status">
          {revised && 'Расчёт обновлён · '}
          {result.source==='TOMTOM'?'Время с учётом трафика':('Пробки '+result.trafficLevel+' из 10')}
          {result.surge>1 && ' · Спрос ×'+result.surge.toLocaleString('ru-RU')}
        </p>}
        {result ? <div className="summary" aria-live="polite">
          <strong>{collapsed?paymentName(payment):tariffs[tariff]}</strong>
          <span>{approximate(result) && '≈ '}{Math.max(1,Math.ceil(result.route.travelTimeInSeconds/60))} мин · {' '}
            {(result.route.distanceMeters/1000).toLocaleString('ru-RU',{maximumFractionDigits:2})} км</span>
        </div> : !error && (locating || loading || addressing || collapsed || !home) &&
          <p className="hint" role="status">{hint}</p>}
        {(result || canRetry) && <button className="primary" disabled={locked || locating || addressing}
          onClick={canRetry ? ()=>change(points,active) : reviewRoute ? ()=>setReviewRoute(false) : order}>{reviewRoute?'К тарифам':action}<Icon name="arrow"/></button>}
      </div>
    </section>
    <CityMap positions={positions} result={result} locating={locating} locate={locate} locked={locked}
      onPoint={point => { if (!locked) { choose(active, { ...point, pending: true }); setCollapsed(false) } }}/>
  </div>
}
