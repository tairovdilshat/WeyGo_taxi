// Excel XML Spreadsheet 2003. All text, including names and addresses, is explicitly typed.
const escapeXml = text => String(text).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')
export function workbook({days,drivers,routes,hours}){
 const sheet=(title,rows)=>'<Worksheet ss:Name="'+title+'"><Table>'+rows.map(row=>'<Row>'+row.map(cell=>
  '<Cell><Data ss:Type="'+(typeof cell==='number'?'Number':'String')+'">'+escapeXml(cell)+'</Data></Cell>').join('')+'</Row>').join('')+'</Table></Worksheet>'
 return '<?xml version="1.0" encoding="UTF-8"?><?mso-application progid="Excel.Sheet"?>'+
 '<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">'+
 sheet('По дням',[['Дата','Заказы','Поездки','Оборот','Комиссия','Водителям'],...days.map(d=>[d.date,d.orders,d.trips,d.revenue,d.fee,d.revenue-d.fee])])+
 sheet('Водители',[['ID','Имя','Поездки','Оборот','Комиссия','Начислено'],...drivers.map(d=>[d.id,d.name,d.trips,d.amount,d.fee,d.amount-d.fee])])+
 sheet('Маршруты',[['Маршрут','Поездки'],...routes.map(r=>[r.name,r.count])])+
 sheet('Спрос',[['Час','Заказы'],...hours.map((n,i)=>[i,n])])+'</Workbook>'
}
export function downloadReport(report){
 const a=document.createElement('a')
 a.href=URL.createObjectURL(new Blob([workbook(report)],{type:'application/vnd.ms-excel'}))
 a.download='WeyGo-'+report.days[0].date+'-'+report.days.at(-1).date+'.xml'
 a.click()
 setTimeout(()=>URL.revokeObjectURL(a.href),1000)
}
