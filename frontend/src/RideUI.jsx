import React, {useRef} from 'react'


const icons = {
  home:'M3 10l9-7 9 7v11h-7v-7h-4v7H3Z',
  work:'M8 7V4h8v3M3 7h18v13H3zM3 12q9 4 18 0M12 12v4',
  chat:'M4 18V5h16v13H9l-5 3ZM8 10h8m-8 4h4',

  search:'M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0Zm-2 5 6 6',
  pin:'M19 10c0 5-7 11-7 11S5 15 5 10a7 7 0 1 1 14 0Zm-5 0a2 2 0 1 1-4 0 2 2 0 0 1 4 0Z',
  clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0ZM12 7v5l3 2',
  arrow:'M5 12h14m-6-6 6 6-6 6',back:'M19 12H5m6-6-6 6 6 6',
  gps:'m3 11 18-8-8 18-2-8Z',
  swap:'M7 20V4L3 8m4-4 4 4m6-4v16l4-4m-4 4-4-4',
  menu:'M3 6h18M3 12h18M3 18h18',
  person:'M16 8a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM4 21a8 7 0 0 1 16 0',
  power:'M12 2v9m-6-6a9 9 0 1 0 12 0',
  wallet:'M20 8H5a2 2 0 0 1 0-4h12v4M3 6v12q0 2 2 2h15V8m0 4h-5v4h5',
  settings:'M3 7h3m4 0h11M3 17h11m4 0h3M10 7a2 2 0 1 1-4 0 2 2 0 1 1 4 0Zm8 10a2 2 0 1 1-4 0 2 2 0 1 1 4 0Z',
  check:'m4 12 5 5L20 6',close:'m6 6 12 12M6 18 18 6'
}
export function Icon({name,size=20}) {
  return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
    strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={icons[name]}/></svg>
}

export function SheetHandle({fold,setFold}) {
  const drag=useRef(null)
  return <button className="sheet-toggle" aria-expanded={!fold} aria-label={fold?'Развернуть панель':'Свернуть панель'}
    onPointerDown={e=>{drag.current=e.clientY;e.currentTarget.setPointerCapture(e.pointerId)}}
    onPointerUp={e=>{
      if(typeof drag.current==='number' && Math.abs(e.clientY-drag.current)>18){
        setFold(e.clientY>drag.current)
        drag.current='swiped'
      }
    }}
    onPointerCancel={()=>{drag.current=null}}
    onClick={e=>{if(!e.detail || drag.current!=='swiped')setFold(!fold);drag.current=null}}><span/></button>
}


export function Car({type='COMFORT',hero=false}){
  return <img className={hero?'hero-auto':'car'} src={'/ride-ui/cars/'+type.toLowerCase()+'.png'}
    width="388" height="192" alt="" draggable="false"/>
}

export function Skeleton({label='Загрузка',compact=false}){
  return <div className={'skeleton'+(compact?' compact':'')} role="status" aria-label={label}>
    <i/><i/><i/>
  </div>
}
