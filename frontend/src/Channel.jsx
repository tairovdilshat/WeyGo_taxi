import React,{useEffect,useRef,useState} from 'react'
import {createPortal} from 'react-dom'
import {request} from './api.js'
import {gpsPayload} from './motion.js'
import {Icon} from './RideUI.jsx'

let sound
export function enableSound(){
  try{
    sound??=new AudioContext()
    sound.resume().catch(()=>{})
  }catch{}
}
export function alertUser(title){
  if(sound?.state==='running'){
    const osc=sound.createOscillator(), gain=sound.createGain()
    osc.frequency.value=740
    gain.gain.value=.05
    gain.gain.exponentialRampToValueAtTime(.001,sound.currentTime+.2)
    osc.connect(gain).connect(sound.destination)
    osc.start()
    osc.stop(sound.currentTime+.21)
  }
  if(document.hidden && window.Notification?.permission==='granted'){
    try{new Notification('WeyGo',{body:title,tag:'weygo-trip'})}catch{}
  }
}

export function useChannel(ride,role,gps,notify=true){
  const id=['ASSIGNED','IN_PROGRESS'].includes(ride?.status)?ride.id:null
  const url=id?role+'/trips/'+id:null
  const latest=useRef(null)
  latest.current=gps
  const [state,setState]=useState({})
  const [error,setError]=useState(false)
  const [seen,setSeen]=useState(0)
  const [open,setOpen]=useState(false)
  const sharing=role==='driver' && !!gpsPayload(gps).point
  const enabled=useRef(notify)
  enabled.current=notify
  const last=useRef(0)
  useEffect(()=>{
    setError(false)
    setOpen(false)
    setSeen(0)
    setState({})
    last.current=0
  },[url])
  useEffect(()=>{
    if(!url)return
    let timer,expiry,deadline
    let controller,stopped=false
    async function refresh(){
      controller=new AbortController()
      const {signal}=controller
      deadline=setTimeout(()=>controller.abort(),8500)
      const start=performance.now()
      try{
        const data=await request(url,role==='driver'?'PUT':'GET',
          role==='driver' ? gpsPayload(sharing?latest.current:null) : undefined,signal)
        if(signal.aborted)return
        clearTimeout(expiry)
        const ttl=data.validMillis-(performance.now()-start)
        setState(prev=>{
          const latestId=data.messages.at(-1)?.id||0
          const pending=prev.url===url ? prev.messages.filter(m=>m.id>latestId) : []
          return {url,point:ttl>0?data.point:null,messages:[...data.messages,...pending].slice(-50)}
        })
        if(ttl>0)expiry=setTimeout(()=>setState(s=>({...s,point:null})),ttl)
        setError(false)
        const incoming=data.messages.filter(m=>m.sender!==role.toUpperCase()).at(-1)
        if(incoming && incoming.id>last.current){
          last.current=incoming.id
          if(enabled.current)alertUser('Новое сообщение в поездке')
        }
      }catch{
        if(!stopped){setError(true);setState(s=>({...s,point:null}))}
      }
      clearTimeout(deadline)
      if(!stopped)timer=setTimeout(refresh,2200)
    }
    refresh()
    return ()=>{stopped=true;controller.abort();clearTimeout(timer);clearTimeout(deadline);clearTimeout(expiry)}
  },[url,role,sharing])
  const messages=state.url===url ? state.messages||[] : []
  useEffect(()=>{if(open)setSeen(messages.at(-1)?.id||0)},[open,messages.at(-1)?.id])
  const unread=messages.filter(m=>m.sender!==role.toUpperCase() && m.id>seen).length
  function append(msg){
    setState(s=>{
      if(s.url!==url)return {url,messages:[msg]}
      return s.messages.some(m=>m.id===msg.id)?s:{...s,messages:[...s.messages,msg]}
    })
  }
  return {url,role,open,setOpen,unread,messages,append,error,
    point:state.url===url && (role==='client'||sharing)?state.point:null}
}

export function Contact({channel:c}){
  const dialog=useRef(null), log=useRef(null)
  const [text,setText]=useState('')
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const [permission,setPermission]=useState(window.Notification?.permission)
  const driver=c.role==='driver'
  useEffect(()=>{
    if(c.open && log.current)log.current.scrollTop=log.current.scrollHeight
  },[c.open,c.messages.at(-1)?.id])
  async function send(e){
    e.preventDefault()
    if(!text.trim()||busy)return
    setBusy(true)
    try{
      c.append(await request(c.url+'/messages','POST',{body:text.trim()}))
      setText('')
      setError('')
    }catch(err){setError(err.message)}
    finally{setBusy(false)}
  }
  return <div className="ride-contact">
    <button className={c.unread?'primary':'secondary'} onClick={()=>{
      enableSound()
      c.setOpen(true)
      dialog.current.showModal()
    }}><Icon name="chat" size={19}/>Чат с {driver?'пассажиром':'водителем'}{c.unread?' · '+c.unread:''}</button>
    {c.unread>0 && <small role="status">Новое сообщение</small>}
    {c.error && <small role="status">Восстанавливаем связь. Сообщения и положение машины могут обновляться с задержкой.</small>}
    {createPortal(<dialog className="driver-drawer" ref={dialog} onClose={()=>c.setOpen(false)} aria-label="Чат поездки">
      <div>
        <div className="drawer-header"><h2>{driver?'Пассажир':'Водитель'}</h2>
          <button aria-label="Закрыть" onClick={()=>dialog.current.close()}><Icon name="close"/></button>
        </div>
        {permission==='default' && <button className="secondary" onClick={async()=>{
          try{setPermission(await Notification.requestPermission())}catch{setError('Уведомления доступны только внутри приложения')}
        }}>Разрешить уведомления браузера</button>}
        <div ref={log} className="chat-log" role="log">
          {!c.messages.length && <small>Здесь можно уточнить место встречи.</small>}
          {c.messages.map(m=><div key={m.id} className={m.sender===c.role.toUpperCase()?'mine':''}>
            {m.body}<time>{new Date(m.sentAt).toLocaleTimeString('ru-RU',{hour:'2-digit',minute:'2-digit'})}</time>
          </div>)}
        </div>
        <div className="replies">
          {(driver?['Уже подъезжаю','Я на месте']:['Уже выхожу','Где вы стоите?']).map(phrase=>
            <button key={phrase} type="button" disabled={busy} onClick={()=>setText(phrase)}>{phrase}</button>)}
        </div>
        <form className="chat-compose" onSubmit={send}>
          <input value={text} disabled={busy} onChange={e=>setText(e.target.value)} aria-label="Сообщение" placeholder="Сообщение" maxLength={500}/>
          <button className="primary" disabled={busy || !text.trim()} aria-label="Отправить"><Icon name="arrow"/></button>
        </form>
        {error && <p role="alert">{error}</p>}
      </div>
    </dialog>,document.body)}
  </div>
}
