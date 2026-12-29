export type Run = (action:()=>Promise<void>, message:string)=>Promise<void>
export const base='/api/v1/candidate'
export async function request<T=void>(path:string,body?:object):Promise<T> {
  const multipart=body instanceof FormData
  const res=await fetch(base+path,body ? {method:'POST',
    headers: multipart?{'X-HM-Request':'1'}:{'X-HM-Request':'1','Content-Type':'application/json'},
    body:multipart?body:JSON.stringify(body)} : {})
  const value=await res.json().catch(()=>null)
  if (!res.ok) throw new Error(res.status===413?'Tệp CV vượt quá 10 MB.':value?.message || 'Không thể xử lý yêu cầu. Hãy thử lại.')
  return value
}
