export const policy='recruiter-1'
export const root='/api/v1/applications'
export const consentText='Cho phép công ty dùng AI phân tích CV đã nộp cho riêng đơn và bản JD này.'
export async function applications<T>(path:string,body?:object,key?:string,signal?:AbortSignal):Promise<T>{
  const res=await fetch(root+path,body?{method:'POST',headers:{'X-HM-Request':'1','Content-Type':'application/json',
    ...(key?{'Idempotency-Key':key}:{})},body:JSON.stringify(body)}:{signal})
  const data=await res.json().catch(()=>null)
  if(!res.ok) throw new Error(data?.message||(res.status===401?'Hãy đăng nhập để xem đơn.':'Không thể xử lý yêu cầu. Vui lòng thử lại.'))
  return data
}
