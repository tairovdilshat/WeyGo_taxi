// Fixed 5 km example with 15 minutes of free-flow driving.
// Rates and multipliers have two decimal places, so round the final sum only.
export function sampleFares(rates,timeFactor,surge){
  const hundredths=n=>Math.round(Number(n)*100)
  const seconds=9*hundredths(timeFactor)
  const amount=(hundredths(rates.base)+5*hundredths(rates.km))*60+seconds*hundredths(rates.minute)
  const prices={}
  for(const key of ['economy','comfort','business']){
    prices[key]=Math.round(amount*hundredths(rates[key])*hundredths(surge)/60000000)
  }
  return {seconds,prices}
}
