import {useChannel,Contact,alertUser} from './Channel.jsx'
import {paymentName} from './PassengerMenu.jsx'
import {Icon,SheetHandle,Car} from './RideUI.jsx'
import React, { useEffect, useState } from 'react'
import CityMap from './CityMap.jsx'
import { request } from './api.js'

import { fares,km } from './motion.js'
import { useJourney,JourneyInfo } from './Journey.jsx'

const titles = { WAITING:'Ищем водителя', ASSIGNED:'Водитель едет к вам', ARRIVED:'Водитель ожидает',
  IN_PROGRESS:'В пути', COMPLETED:'Поездка завершена', CANCELLED:'Заказ отменён' }

export default function LiveRide({ initial, quote, reset }) {
  const [state,setState] = useState({ ride:initial })
  const [route,setRoute] = useState(quote)
  const [fold,setFold] = useState(false)
  const confirmCancel = React.useRef(null)
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  const { ride, driver } = state
  const channel=useChannel(ride,'client')
  const journey=useJourney(ride,'client',channel.point,route)
  async function rate(stars){
    setBusy(true)
    try { setState(await request(url+'/rating','POST',{stars}));setError('') }
    catch(e){setError(e.message)}
    finally {setBusy(false)}
  }
  const stage = ride.status === 'ASSIGNED' && ride.arrived ? 'ARRIVED' : ride.status
  const previous=React.useRef(stage)
  useEffect(()=>{
    if(previous.current!==stage)alertUser(titles[stage])
    previous.current=stage
  },[stage])
  const terminal = ['COMPLETED','CANCELLED'].includes(stage)
  const url = 'client/rides/' + initial.id
  useEffect(() => {
    confirmCancel.current?.close()
    setFold(false)
  }, [stage])

  useEffect(() => {
    if (terminal || busy) return
    const controller = new AbortController()
    let timer
    async function poll() {
      try {
        const next = await request(url,'GET',undefined,controller.signal)
        if (!controller.signal.aborted) { setState(next); setError('') }
      } catch (e) { if (!controller.signal.aborted) setError(e.message) }
      if (!controller.signal.aborted) timer = setTimeout(poll,2500)
    }
    poll()
    return () => { controller.abort(); clearTimeout(timer) }
  }, [url,terminal,busy])

  useEffect(() => {
    if (quote || !initial.from) return
    const controller = new AbortController()
    request('routes/estimate','POST',{from:initial.from,to:initial.to,allowOsrm:true},controller.signal)
      .then(data => { if (!controller.signal.aborted) setRoute(data) })
      .catch(() => { if (!controller.signal.aborted) setRoute({source:'FALLBACK',route:{points:[initial.from,initial.to]}}) })
    return () => controller.abort()
  }, [initial,quote])

  async function cancel() {
    setBusy(true)
    try {
      setState(await request(url+'/cancel','POST'))
      setError('')
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }

  const seconds = ride.seconds ?? quote?.route.travelTimeInSeconds ?? 1
  const meters = ride.meters ?? quote?.route.distanceMeters

  const waiting = stage === 'WAITING'
  const shortAddress = stage === 'IN_PROGRESS' ? ride.destination : ride.pickup
  const price = ride.price ?? ride.priceSom
  const minutes = Math.max(1, Math.ceil((stage === 'COMPLETED' ? ride.elapsedSeconds ?? seconds : seconds) / 60))
  const positions = React.useMemo(() => [ride.from,ride.to], [ride.from?.lat,ride.from?.lon,ride.to?.lat,ride.to?.lon])
  return <div className={'trip live' + (waiting ? ' seeking' : '') + (fold ? ' folded' : '')}>
    <section className="planner" aria-label="Текущая поездка">
      <SheetHandle fold={fold} setFold={setFold}/>
      <div className="live-head" key={stage}>
        {stage==='COMPLETED' && <span className="success-mark"><Icon name="check"/></span>}
        <div className="ride-heading">
          <div>
            <h1 role="status">{titles[stage]}{waiting && <span className="search-dots" aria-hidden="true"><i/><i/><i/></span>}</h1>
            <small>{fares[ride.tariff]} · {paymentName(ride.payment)} · №{ride.id}</small>
          </div>
          {waiting && <Car type={ride.tariff}/>}
        </div>
        {fold && !terminal && <div className="fold-summary"><span>{shortAddress}</span><strong>{price} сом</strong></div>}
        {stage==='ARRIVED' && <p role="alert">Машина на месте. Выходите к точке А.</p>}
        <JourneyInfo eta={journey.eta} driving={stage==='IN_PROGRESS'}/>
      </div>
      <div className="trip-fields">
        {driver && !terminal && <div className="vehicle">
          <div className="driver-monogram" aria-hidden="true">{driver.name?.trim()[0]}</div>
          <strong>{driver.name}</strong><span>{[driver.color,driver.brand,driver.model].filter(Boolean).join(' ')}</span>
          {driver.plate && <b>{driver.plate}</b>}
        </div>}
        {stage==='COMPLETED' && <div className="receipt-title"><div><small>{driver?.name}</small><strong>{fares[ride.tariff]}</strong></div><Car type={ride.tariff}/></div>}
        <div className="drive-stops"><div><b>А</b>{ride.pickup}</div><div><b>Б</b>{ride.destination}</div></div>
        {stage!=='CANCELLED' && <div className="total">
          <span><Icon name="clock" size={16}/>{stage==='COMPLETED' ? '' : '≈ '}{minutes} мин{meters!=null && ' · '+km(meters)}</span>
          <strong>{price} <em>сом</em></strong>
        </div>}
        {stage==='COMPLETED' && <div className="rating">
          <strong>{ride.rating ? 'Спасибо за оценку' : 'Как прошла поездка?'}</strong>
          <div>{[1,2,3,4,5].map(stars=><button key={stars} disabled={busy} aria-pressed={stars===ride.rating}
            aria-label={stars+' из 5'} onClick={()=>rate(stars)}>{stars<=ride.rating?'★':'☆'}</button>)}</div>
        </div>}
      </div>
      <div className="checkout">
        {error && <p role="alert">{error}</p>}
        {channel.url && <Contact key={ride.id} channel={channel}/>}
        {terminal ? <button className="primary" onClick={reset}>Новая поездка</button> :
          stage!=='IN_PROGRESS' && <button className="secondary" disabled={busy} onClick={()=>confirmCancel.current.showModal()}>Отменить заказ</button>}
      </div>
    </section>
    {!terminal && stage!=='IN_PROGRESS' && <dialog ref={confirmCancel} className="cancel-ride" aria-labelledby="cancel-title">
      <h2 id="cancel-title">Отменить заказ?</h2>
      <p>{waiting ? 'Поиск водителя остановится.' : 'Водитель увидит, что вы отменили поездку.'}</p>
      <button className="primary" onClick={()=>confirmCancel.current.close()}>Оставить заказ</button>
      <button className="secondary" disabled={busy} onClick={()=>{confirmCancel.current.close(); cancel()}}>Да, отменить</button>
    </dialog>}
    <CityMap positions={positions} result={route} journey={journey} ride={ride} locked/>
  </div>
}
