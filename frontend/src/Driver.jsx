import {useChannel,Contact,alertUser,enableSound} from './Channel.jsx'
import {paymentName} from './PassengerMenu.jsx'
import {Icon,SheetHandle,Car,Skeleton} from './RideUI.jsx'
import React, { useEffect, useMemo, useRef, useState } from 'react'
import {buildGuide,nextTurn} from './navigation.js'
import CityMap from './CityMap.jsx'
import { request } from './api.js'

import DriverMenu, { usePreferences } from './DriverMenu.jsx'
import usePosition from './usePosition.js'
import { nearby,km,fares,gpsPayload } from './motion.js'
import { useJourney,JourneyInfo } from './Journey.jsx'
const feed = 'driver/rides'


function Ticket({ ride, children }) {
  return <article className="ticket">
    <div className="fare-row">
      <strong>{ride.price.toLocaleString('ru-RU')} сом</strong>
      <div className="fare-class"><Car type={ride.tariff}/><span>{fares[ride.tariff]}</span></div>
    </div>
    <p className="drive-meta">{(ride.meters / 1000).toLocaleString('ru-RU',{ maximumFractionDigits:2 })} км
      {' · '}{Math.ceil(ride.seconds / 60)} мин · {paymentName(ride.payment)} · №{ride.id}</p>
    <div className="drive-stops">
      <div><b>А</b>{ride.pickup}</div>
      <div><b>Б</b>{ride.destination}</div>
    </div>
    {children}
  </article>
}

export default function Driver() {
  const [prefs,toggle] = usePreferences()
  const [notice,setNotice] = useState('')
  const seen=useRef(null)
  const [board,setBoard] = useState(null)
  const [done,setDone] = useState(null)
  const [error,setError] = useState('')
  const [busy,setBusy] = useState(false)
  const [route,setRoute] = useState(null)
  const [fold,setFold] = useState(false)
  const version = useRef(0)
  const sending = useRef(false)
  const active = board?.active
  const online = board?.available
  const driving = active?.status === 'IN_PROGRESS'
  const arrived = active?.arrived
  const ride = active || done
  const gps=usePosition(online)
  const [shareError,setShareError]=useState(false)
  const currentPoint=gpsPayload(gps).point
  const availablePoint=gps.mode==='manual' ? gps.point : currentPoint
  const fix=useRef(null)
  fix.current=gps
  useEffect(()=>{
    if(!online) return
    const control=new AbortController()
    let timer
    async function send(){
      const sample=fix.current
      const manual=sample.mode==='manual'
      const point=manual ? sample.point : gpsPayload(sample).point
      const attempt=new AbortController()
      const stop=()=>attempt.abort()
      control.signal.addEventListener('abort',stop,{once:true})
      const deadline=setTimeout(stop,8000)
      try {
        await request('driver/position','PUT',{point,manual},attempt.signal)
        if(!control.signal.aborted)setShareError(false)
      } catch {
        if(!control.signal.aborted)setShareError(true)
      }
      clearTimeout(deadline)
      control.signal.removeEventListener('abort',stop)
      if(!control.signal.aborted)timer=setTimeout(send,3000)
    }
    send()
    return ()=>{control.abort();clearTimeout(timer)}
  },[online,gps.mode,Boolean(availablePoint)])
  const pending=board?.review==='PENDING'
  const rejected=board?.review==='REJECTED'
  const channel=useChannel(active,'driver',gps,prefs.notify)
  const journey=useJourney(active,'driver',currentPoint,route)
  const navigating=online && active && (driving || !arrived)
  const leg=driving ? route?.route?.points : journey.approach
  const estimated=driving ? ['FALLBACK','DEMO'].includes(route?.source) : leg.length<=2
  const guide=useMemo(()=>estimated ? null : buildGuide(leg),[leg,estimated])
  const turn=useMemo(()=>navigating && nextTurn(guide,currentPoint,driving?'До точки Б':'До пассажира'),
    [navigating,guide,currentPoint,driving])
  useEffect(()=>{
    if(matchMedia('(max-width:768px)').matches) setFold(!!online && (gps.mode==='pick' || (!!active && !!currentPoint)))
  },[active?.id,driving,online,gps.mode,Boolean(currentPoint)])
  useEffect(()=>{if(channel.unread)setFold(false)},[channel.unread])
  const offers=useMemo(()=>nearby(board?.offers||[],gps.point),[board?.offers,gps.point])
  useEffect(()=>{
    if(!online || ride){seen.current=null;setNotice('');return}
    const ids=board.offers.map(item=>item.id)
    if(prefs.notify && seen.current && ids.some(id=>!seen.current.has(id))){
      alertUser('Поступил новый заказ')
      setNotice('Поступил новый заказ')
      setFold(false)
    }
    seen.current=new Set(ids)
  },[board,online,ride,prefs.notify])
  useEffect(()=>{
    if(!notice)return
    const timer=setTimeout(()=>setNotice(''),3500)
    return ()=>clearTimeout(timer)
  },[notice])
  useEffect(()=>{
    if(!done || !prefs.auto || !online)return
    const timer=setTimeout(()=>setDone(null),3000)
    return ()=>clearTimeout(timer)
  },[done,prefs.auto,online])

  useEffect(() => {
    if (done || busy) return
    const controller = new AbortController()
    let timer
    async function refresh() {
      const id = version.current
      try {
        const data = await request(feed,'GET',undefined,controller.signal)
        if (!controller.signal.aborted && id === version.current) {
          if(active && !data.active){
            setError('Заказ больше не активен')
            if(prefs.notify)alertUser('Заказ больше не активен')
          }else setError('')
          setBoard(data)
        }
      } catch (e) {
        if (!controller.signal.aborted && id === version.current) setError(e.message)
      } finally {
        if (!controller.signal.aborted) timer = setTimeout(refresh, 2500)
      }
    }
    refresh()
    return () => { controller.abort(); clearTimeout(timer) }
  }, [busy,done,active?.id,prefs.notify])

  async function act(step, item) {
    if (sending.current) return
    enableSound()
    sending.current = true
    version.current++
    setBusy(true)
    setError('')
    try {
      if (step === 'toggle') {
        const status = await request('driver/availability','PUT',{ available:!online })
        setBoard({ ...board, available:status.available, offers:[] })
      } else {
        const next = await request(feed + '/' + item.id + '/' + step,'POST',step==='accept'?availablePoint:undefined)
        if (step === 'skip') setBoard(next)
        else if (step==='cancel') setBoard({...board,active:null,offers:[]})
        else if (step === 'complete') {
          setDone(next)
          setBoard({ ...board, active:null, offers:[] })
        } else setBoard({ ...board, active:next, offers:[] })
      }
      if (!['accept','start'].includes(step)) setFold(false)
    } catch (e) { setError(e.message) }
    finally { sending.current = false; setBusy(false) }
  }

  // Polling refreshes the board but must not recenter the map or recalculate a route.
  const positions = useMemo(() => {
    if (!ride) return [null,null]
    return [ride.from,ride.to]
  }, [ride?.id])
  useEffect(() => {
    if (done) return
    setRoute(null)
    if (!active) return
    const controller = new AbortController()
    request(feed + '/' + active.id + '/route','POST',undefined,controller.signal)
      .then(data => { if (!controller.signal.aborted) setRoute(data) })
      .catch(() => {
        if (!controller.signal.aborted) setRoute({ source:'FALLBACK', route:{ points:positions } })
      })
    return () => controller.abort()
  }, [positions,done])

  const heading = done ? 'Поездка завершена' : driving ? 'Везите пассажира' : arrived ? 'Ожидайте пассажира' : active ? 'К пассажиру' :
    !board ? 'Нет связи' : !online ? 'Вы офлайн' : board.offers.length ? 'Заказы рядом' : 'В ожидании заказа'
  const approximate = ['FALLBACK','DEMO'].includes(route?.source)
  return <div className={'trip cockpit' + (fold ? ' folded' : '')}>
    <DriverMenu online={online} done={done} prefs={prefs} toggle={toggle}/>
    <section className="planner" aria-label="Панель водителя">
      <SheetHandle fold={fold} setFold={setFold}/>
      {!board && !error ? <Skeleton label="Загружаем смену"/> : (!online && !ride) ? <div className="shift-start">
        <div className="welcome-title">
          <div><small><Icon name="pin" size={15}/>Водитель</small><h1>{heading}</h1></div>
          <Car hero type="BUSINESS"/>
        </div>
        <button className="primary" role="switch" aria-label="На линии" aria-checked="false"
          disabled={busy || !board || pending || rejected} onClick={()=>act('toggle')}><Icon name="power"/>{pending?'Документы на проверке':rejected?'Заявка отклонена':'Выйти на линию'}</button>
        <small className="location-notice">На линии вашу позицию видит диспетчер. Во время заказа пассажир видит положение машины по GPS.</small>
      </div> : <div className="shift">
        <strong>{online && active ? heading : online?'На линии':'Офлайн'}</strong>
        <button role="switch" aria-label="На линии" aria-checked={!!online}
          disabled={busy || !board || pending || rejected} onClick={()=>act('toggle')}><span/></button>
      </div>}
      {notice && <p role="status" className="order-note">{notice}</p>}
      {error && <p className="drive-alert" role="alert">{error}</p>}
      <div className="trip-fields">
        {(!active || !online) && (online || ride) && <h1 key={heading} aria-live="polite">{heading}</h1>}
        {online && <div className="position-choice">
          <span>{gps.mode==='pick'?'Укажите, где вы':gps.mode==='manual'?'Место выбрано на карте':currentPoint?'Местоположение определено':gps.point?'Уточняем ваше место…':'Определяем ваше место…'}</span>
          {gps.mode!=='pick' && <button onClick={()=>{gps.change('pick');if(matchMedia('(max-width:768px)').matches)setFold(true)}}>На карте</button>}
          {gps.mode!=='gps' && <button onClick={()=>gps.change('gps')}>Определить</button>}
        </div>}
        {active && <JourneyInfo eta={journey.eta} driving={driving}/>}
        {ride ? <>
          {done && <div className="net-payout"><span>Ваш заработок</span><strong>{done.net.toLocaleString('ru-RU')} сом</strong></div>}
          <Ticket ride={ride}/>
          {active && !online && <p className="drive-note">После поездки новые заявки не поступят.</p>}
          {active && approximate && <p className="drive-note">Маршрут показан приблизительно.</p>}
        </> : online && (!offers.length ?
          <div className="drive-empty"><div className="radar" aria-hidden="true"><Icon name="gps" size={24}/></div><p>Ищем поездки поблизости</p></div> :
          offers.slice(0,30).map(item => <Ticket key={item.id} ride={item}>
            {item.pickupMeters!=null && <p className="pickup-info">Подача ≈ {km(item.pickupMeters)} · {item.pickupMinutes} мин</p>}
            <div className="offer-actions">
              <button className="secondary" disabled={busy} onClick={() => act('skip',item)}>Пропустить</button>
              <button className="primary" disabled={busy || !availablePoint} onClick={() => act('accept',item)}>Принять</button>
            </div>
          </Ticket>))}
        {online && shareError && <p role="alert">Не удалось обновить позицию на карте диспетчера.</p>}
      </div>
      {ride && <div className="checkout">
        {active && <Contact key={active.id} channel={channel}/>}
        {active && !driving && <button className="cancel-drive" disabled={busy} onClick={()=>{
          if(window.confirm('Отменить заказ до начала поездки?'))act('cancel',active)
        }}>Отменить заказ</button>}
        {done ? <button className="primary" disabled={busy} onClick={() => {setDone(null);setFold(false)}}>
          {online ? 'Готов к следующим заказам' : 'Вернуться к смене'}</button> :
        <button className="primary" disabled={busy} onClick={() => act(driving ? 'complete' : arrived ? 'start' : 'arrive', active)}>
          {driving ? 'Завершить поездку' : arrived ? 'Начать поездку' : 'Я на месте'}</button>}
      </div>}
    </section>
    {online && gps.mode==='pick' && <div className="pick-tip">{window.isSecureContext?'Укажите на карте, где вы находитесь':'Для GPS нужен HTTPS. Укажите своё место на карте.'}</div>}
    {turn && <aside className="turn-guide" aria-label="Следующий манёвр">
      <b aria-hidden="true">{turn.symbol}</b>
      <div><strong>{turn.text}</strong><span>{turn.detail}</span></div>
    </aside>}
    <CityMap driverMode followKey={online ? (active?.id || 'shift') + (driving ? '-ride' : '-pickup') : null}
      gps={availablePoint} journey={journey} ride={ride} onPoint={online && gps.mode==='pick' ? point=>{gps.pick(point);setFold(false)} : undefined} positions={positions} result={ride ? route : null} locked/>
  </div>
}
