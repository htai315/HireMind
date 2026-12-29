import { useState } from 'react'
import { Bookmark, BookmarkCheck, EyeOff, ThumbsDown, ThumbsUp } from 'lucide-react'
import { api, type Job } from './model'
import { Options } from './JobContent'

type Choice={kind:string;id:string;title:string|null;reason:string|null;hidden:boolean}
export type Settings={role?:string;grant?:string;choices?:Choice[];rev?:number;rerank?:boolean}
export type Hit=Job & {company_id:string;keyword_rank:number|null;vector_rank:number|null;
  section?:string;evidence?:string;secondary?:string}
export type Results={items:Hit[];more:boolean;outcome:string;required:number;noOffice?:boolean}
type Props={settings:Settings;refresh:()=>void}
type Write=(change:object)=>Promise<void>
const labels:Record<string,string>={RRF:'Kết hợp từ khóa và ngữ nghĩa',RERANKED:'Kết hợp · đã xếp lại bằng mMARCO',
  KEYWORD_FALLBACK:'Chưa có kết quả vector. Đang dùng từ khóa.',RRF_FALLBACK:'Đang dùng thứ tự kết hợp vì chưa thể xếp lại.'}
const reasons:Record<string,string>={SALARY:'Lương',LOCATION:'Địa điểm',SKILLS:'Kỹ năng',LEVEL:'Cấp bậc',
  COMPANY:'Công ty',APPLIED:'Đã ứng tuyển',OTHER:'Lý do khác'}
const sections:Record<string,string>={title:'Vị trí',description:'Mô tả',mandatory:'Bắt buộc',preferred:'Ưu tiên',experience:'Kinh nghiệm'}

export function useDiscovery(refresh:()=>void){
  const [busy,wait]=useState(false)
  const [problem,fail]=useState('')
  const write:Write=async change=>{
    if(busy)return
    wait(true);fail('')
    try{await api('/discovery',change);refresh()}
    catch(e){fail((e as Error).message)}
    finally{wait(false)}
  }
  return {write,busy,problem}
}

export function Preferences({settings,refresh}:Props) {
  const {write,busy,problem}=useDiscovery(refresh)
  const params=new URLSearchParams(location.search)
  const hidden=settings.choices?.filter(c=>c.kind.startsWith('HIDE'))||[]
  const saved=settings.choices?.filter(c=>c.kind==='SAVE')||[]
  if(settings.role==='ADMIN')return <div className="panel spread">
    <div><strong>Xếp hạng lại kết quả · mMARCO</strong><p>Áp dụng cho tối đa 15 tin đầu khi tìm theo nghĩa hoặc dùng gợi ý.</p></div>
    <button type="button" disabled={busy} onClick={()=>void write({action:'RERANK',revision:settings.rev,enabled:!settings.rerank})}>
      {settings.rerank?'Tắt xếp hạng lại':'Bật xếp hạng lại'}</button>
    {problem && <p role="alert">{problem}</p>}
  </div>
  if(settings.role!=='CANDIDATE')return null
  return <section className="panel discovery">
    <div className="row">
      <a href={params.has('saved')?'/jobs/':'/jobs/?saved=true'}><Bookmark size={17}/>{params.has('saved')?'Tất cả việc':'Việc đã lưu ('+saved.length+')'}</a>
      {settings.grant && <a href="/jobs/?mode=personal">Gợi ý cho tôi</a>}
      <a href="/candidate/">Hồ sơ và CV</a>
    </div>
    <details><summary>{settings.grant?'Quản lý quyền gợi ý':'Bật gợi ý cá nhân'}</summary>
      <p>Cho phép HireMind dùng mục tiêu nghề nghiệp, chức danh đã khai, kỹ năng và ưu tiên để gợi ý việc. Tệp CV, liên hệ và kết quả đối chiếu vẫn riêng tư.</p>
      <p>Giữ nguyên điều kiện bắt buộc trong hồ sơ. Với lương, hãy ghi rõ mức và kỳ tính, ví dụ “12 triệu VND gross/tháng”.</p>
      {settings.grant?<button type="button" disabled={busy} onClick={()=>void write({action:'REVOKE',grant:settings.grant})}>Thu hồi quyền gợi ý</button>
        :<button type="button" disabled={busy} onClick={()=>void write({action:'GRANT'})}>Cho phép gợi ý theo hồ sơ</button>}
    </details>
    {hidden.length>0 && <details><summary>Đã ẩn ({hidden.length})</summary>
      {hidden.map(c=><div key={c.kind+c.id} className="spread"><span>{c.kind==='HIDE_JOB'?'Tin':'Công ty'} · {c.title||'Không còn công khai'} · {reasons[c.reason||'']}</span>
        <button type="button" disabled={busy} onClick={()=>void write({action:c.kind,id:c.id,remove:true})}>Bỏ ẩn</button></div>)}
    </details>}
    {params.has('saved') && saved.filter(c=>!c.title||c.hidden).map(c=><div key={c.id} className="spread">
      <span>{c.title||'Tin không còn công khai'}</span><button type="button" disabled={busy}
        onClick={()=>void write({action:'SAVE',id:c.id,remove:true})}>Bỏ khỏi danh sách lưu</button></div>)}
    {problem && <p role="alert">{problem}</p>}
  </section>
}

export function ResultInfo({data}:{data:Results}){
  return <>{labels[data.outcome] && <p role="status">{labels[data.outcome]}</p>}
    {data.required>0 && <p>Đã áp dụng {data.required} điều kiện bắt buộc trong hồ sơ cùng bộ lọc trên trang.</p>}
    {data.noOffice && <p>Bạn chọn không đến văn phòng. Tin làm từ xa nhưng yêu cầu có mặt hằng tuần hoặc định kỳ cũng bị loại.</p>}</>
}

export function Evidence({hit,personal}:{hit:Hit;personal:boolean}){
  if(!hit.vector_rank && !personal)return null
  return <details className="why"><summary>{personal?'Vì sao có gợi ý này?':'Xem căn cứ tìm kiếm'}</summary>
    <p>{hit.keyword_rank && hit.vector_rank?'Khớp từ khóa và gần nghĩa':hit.keyword_rank?'Khớp từ khóa':'Gần nghĩa'}
      {personal?' với mục tiêu hoặc kỹ năng trong hồ sơ.':' với nội dung tìm kiếm.'} Hãy kiểm tra lại yêu cầu trước khi nộp.</p>
    {hit.evidence && <p><b>{sections[hit.section||'']||'JD'} · v{hit.version_no}</b> · {hit.evidence}</p>}
    {hit.secondary && hit.secondary!==hit.evidence && <p>Đoạn liên quan · {hit.secondary}</p>}
    {!hit.basis && <p>Cần làm rõ cơ sở lương với công ty.</p>}
    {hit.onsite_frequency!=='NONE' && <p>Vị trí có yêu cầu đến văn phòng.</p>}
  </details>
}

export function Actions({settings,refresh,hit}:{hit:Hit}&Props){
  const [reason,select]=useState('')
  const {write,busy,problem}=useDiscovery(refresh)
  if(settings.role!=='CANDIDATE')return null
  const choices=settings.choices?.filter(c=>c.id===hit.id)||[]
  const saved=choices.some(c=>c.kind==='SAVE')
  const feedback=choices.find(c=>c.kind==='FEEDBACK')?.reason
  return <div className="choices">
    <div className="row">
      <button type="button" disabled={busy} aria-pressed={saved} onClick={()=>void write({action:'SAVE',id:hit.id,remove:saved})}>
        {saved?<BookmarkCheck size={17}/>:<Bookmark size={17}/>}{saved?'Đã lưu':'Lưu việc'}</button>
      {(['USEFUL','IRRELEVANT'] as const).map(value=><button type="button" disabled={busy} key={value}
        aria-label={value==='USEFUL'?'Gợi ý hữu ích':'Gợi ý chưa phù hợp'} aria-pressed={value===feedback}
        onClick={()=>void write({action:'FEEDBACK',id:hit.id,reason:value,remove:feedback===value})}>
        {value==='USEFUL'?<ThumbsUp size={16}/>:<ThumbsDown size={16}/>}</button>)}
    </div>
    <details><summary><EyeOff size={16}/> Ẩn tin hoặc công ty</summary>
      <div className="row"><label>Lý do ẩn<select value={reason} onChange={e=>select(e.target.value)}>
        <option value="">Chọn lý do</option><Options values={reasons}/></select></label>
        <button type="button" disabled={!reason||busy} onClick={()=>void write({action:'HIDE_JOB',id:hit.id,reason})}>Ẩn tin</button>
        <button type="button" disabled={!reason||busy} onClick={()=>void write({action:'HIDE_COMPANY',id:hit.company_id,reason})}>Ẩn công ty</button>
      </div>
    </details>
    {problem && <p role="alert">{problem}</p>}
  </div>
}
