export function chartValues(days,key){
  if(days.length<=31)return days.map(d=>[d.date.slice(5).split('-').reverse().join('.'),d[key]])
  const totals=new Map()
  for(const d of days){
    const month=d.date.slice(0,7)
    totals.set(month,(totals.get(month)||0)+d[key])
  }
  return [...totals].map(([m,n])=>[m.slice(5)+'.'+m.slice(2,4),n])
}
