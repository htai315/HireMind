export type Draft = {
  title:string; position:string; level:string; employment:string; experience:string; headcount:number|null
  proposed_end:string|null; work_mode:string; office:string; allowed:string; onsite_frequency:string
  timezone:string; relocation:boolean; flexible:boolean; kind:string; basis:string|null; period:string
  floor_vnd:number|null; ceiling_vnd:number|null; description:string; mandatory:string; preferred:string
  benefits:string; process:string
}
export const empty:Draft={
  title:'',position:'',level:'Junior',employment:'FULL_TIME',experience:'',headcount:1,
  proposed_end:null,work_mode:'ONSITE',office:'',allowed:'',onsite_frequency:'DAILY',
  timezone:'Asia/Ho_Chi_Minh',relocation:false,flexible:false,kind:'NEGOTIABLE',basis:null,period:'MONTH',
  floor_vnd:null,ceiling_vnd:null,description:'',mandatory:'',preferred:'',benefits:'',process:''
}
export type Job = Draft & {id:string; company:string; version_id:string; version_no:number; closes_at:string; about?:string}
export type Version = Draft & {id:string; state:string; version_no:number}
export type Item = {id:string; company:string; title:string; state:string; last_state:string; restricted:boolean
  eligible:boolean; rev:number; has_draft:boolean; current_version_id:string|null; version_no:number|null
  review:string|null; review_kind:string|null; review_version:string|null; proposed_end:string|null; closes_at:string|null}
export type Desk = {items:Item[];admin:boolean;permissions:string[];more:boolean;draft?:Draft;versions?:Version[]
  events?:{created_at:string;event_type:string;reason?:string;version_id:string}[]}
export const mode={ONSITE:'Tại văn phòng',REMOTE:'Từ xa',HYBRID:'Kết hợp'}
export const level={Intern:'Thực tập',Fresher:'Fresher',Junior:'Junior',Middle:'Middle',Senior:'Senior',Lead:'Lead',Manager:'Quản lý'}
export const employment={FULL_TIME:'Toàn thời gian',PART_TIME:'Bán thời gian',INTERN:'Thực tập',CONTRACT:'Hợp đồng'}
export const kind={NEGOTIABLE:'Thỏa thuận',RANGE:'Khoảng lương',FIXED:'Cố định',MINIMUM:'Từ mức',MAXIMUM:'Tối đa'}
export const period={MONTH:'Tháng',HOUR:'Giờ',PROJECT:'Dự án'}
export const basis={GROSS:'Gross',NET:'Net'}
export const frequency={DAILY:'Mỗi ngày làm việc',WEEKLY:'Hằng tuần',MONTHLY:'Hằng tháng',OCCASIONAL:'Theo đợt',NONE:'Không cần đến văn phòng'}
export const state={DRAFT:'Nháp',OPEN:'Đang tuyển',PAUSED:'Tạm dừng',CLOSED:'Đã đóng',EXPIRED:'Hết hạn'}
export const review={PENDING_REVIEW:'Chờ duyệt',APPROVED:'Đã duyệt',NEEDS_REVISION:'Cần chỉnh sửa',REJECTED:'Đã từ chối',WITHDRAWN:'Đã rút'}
export const label=(dict:Record<string,string>,v:string)=>dict[v]??v
export const date=(s?:string|null)=>s?new Date(s).toLocaleString('vi-VN',{dateStyle:'short',timeStyle:'short'}):'Chưa đặt'
export function local(s:string|null) {
  if(!s) return ''
  const d=new Date(s)
  return new Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().slice(0,16)
}
export function salary(d:Draft) {
  const lo=d.floor_vnd?.toLocaleString('vi-VN'),hi=d.ceiling_vnd?.toLocaleString('vi-VN')
  if(d.kind==='NEGOTIABLE')return 'Thỏa thuận'
  const amount=d.kind==='FIXED'?lo:d.kind==='RANGE'?lo+' – '+hi:d.kind==='MINIMUM'?'Từ '+lo:'Tối đa '+hi
  return (amount||'…')+' ₫/'+label(period,d.period).toLowerCase()+' · '+(d.basis?label(basis,d.basis):'Chưa rõ gross/net')
}
export async function api<T>(path:string,body?:object,signal?:AbortSignal):Promise<T>{
  const res=await fetch('/api/v1/jobs'+path,body?{method:'POST',headers:{'Content-Type':'application/json','X-HM-Request':'1'},
    body:JSON.stringify(body)}:{signal})
  const data=await res.json().catch(()=>null)
  if(!res.ok)throw new Error(data?.message||(res.status===413?'Nội dung quá dài. Hãy rút gọn JD.':'Không thể xử lý. Hãy kiểm tra thông tin và thử lại.'))
  return data
}
