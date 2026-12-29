import { useEffect, useState } from 'react'
import { request } from '../candidate/api'
import type { Version } from '../candidate/Library'
import type { Draft, Job } from '../jobs/model'
import { ExperienceCheck, experienceConflict } from '../jobs/ExperienceCheck'

type Item={id:string;resume_version_id:string;job_version_id:string;title:string;original_name:string;cv_version:number;jd_version:number}
type Finding={term:string;status:string;source?:{chunk:number;section:string;page:number|null;text:string}}
type Criterion={id:string;wording:string;importance:string;needed:number;found:number;evidence:Finding[]}
type Result=Item & {state:string;vector_ready:boolean;experience:string;issues:string[];criteria:Criterion[]}
type Props=({job:Job;terms?:never}|{terms:Draft;job?:never}) & {application?:string;cv?:string;jd?:string}
const labels:Record<string,string>={MENTION:'Có đề cập',USED:'Có mô tả sử dụng',CLARIFY:'Cần làm rõ',
  NO_EVIDENCE:'Chưa có bằng chứng',UNREADABLE:'Chưa thể kiểm tra'}

async function api<T>(url:string,body?:object,signal?:AbortSignal):Promise<T>{
  const r=await fetch('/api/v1/matches'+url,body?{method:'POST',body:JSON.stringify(body),
    headers:{'Content-Type':'application/json','X-HM-Request':'1','Idempotency-Key':crypto.randomUUID()}}:{signal,cache:'no-store'})
  if(!r.ok)throw new Error((await r.json().catch(()=>null))?.message||'Không thể mở đối chiếu. Hãy kiểm tra tài khoản và quyền.')
  return r.status===204?undefined as T:await r.json()
}

export function MatchPermissions(){
  const [items,set]=useState<Item[]>()
  const [error,fail]=useState('')
  useEffect(()=>{
    const control=new AbortController()
    void api<Item[]>('',undefined,control.signal).then(set).catch(e=>{if(!control.signal.aborted)fail(e.message)})
    return ()=>control.abort()
  },[])
  if(!items?.length && !error)return null
  return <details className="sheet">
    <summary>Quyền đối chiếu CV và JD cá nhân ({items?.length||0})</summary>
    {items?.map(row=><p key={row.id}>{row.title} · JD v{row.jd_version} · {row.original_name} · CV v{row.cv_version}
      <button onClick={()=>{
        if(confirm('Thu hồi quyền đối chiếu riêng và xóa kết quả này?'))
          void api('/'+row.id+'/revoke',{}).then(()=>set(old=>old?.filter(x=>x.id!==row.id))).catch(e=>fail(e.message))
      }}>Thu hồi đối chiếu</button>
    </p>)}
    {error && <p role="alert">{error}</p>}
  </details>
}

function Conditions({job}:{job:Job}){
  const [city,choose]=useState('')
  const [minimum,amount]=useState('')
  const comparable=job.basis==='GROSS' && job.period==='MONTH' && job.floor_vnd!=null
  const locations=job.office.split(',').map(v=>v.trim().toLocaleLowerCase('vi'))
  return <details>
    <summary>Kiểm tra địa điểm và mức lương</summary>
    <small>Chỉ kiểm tra trên thiết bị này. So với địa điểm văn phòng và mức lương thấp nhất đã công bố.</small>
    <div className="pair"><label>Địa điểm mong muốn<input value={city} onChange={e=>choose(e.target.value)}/></label>
      <label>Lương gross tối thiểu mỗi tháng (VND)<input type="number" min="1" value={minimum} onChange={e=>amount(e.target.value)}/></label></div>
    {city.trim() && <p>{!job.office?'Chưa có địa điểm văn phòng':locations.includes(city.trim().toLocaleLowerCase('vi'))?'Trùng địa điểm văn phòng':'Chưa khớp địa điểm văn phòng'}</p>}
    {Number(minimum)>0 && <p>{!comparable?'Chưa đủ cơ sở so sánh lương':job.floor_vnd!>=Number(minimum)?'Đạt mức lương mong muốn':'Cận dưới thấp hơn mức mong muốn'}</p>}
  </details>
}

function Report({result:r,terms}:{result:Result;terms:Draft}){
  return <div className="match-report">
    <div className="spread"><h3>CV v{r.cv_version} · JD v{r.jd_version}</h3>
      <small>{r.vector_ready?'MiniLM · đối chiếu kèm nguồn':'Chỉ đối chiếu từ khóa · không có vector'}</small></div>
    <p>Kinh nghiệm theo JD · {r.experience}</p>
    {experienceConflict(terms).length?<ExperienceCheck draft={terms}/>: /^(không yêu cầu kinh nghiệm|không cần kinh nghiệm|no experience required)[.!]?$/i.test(r.experience.trim())
      ?<small>JD xác nhận không yêu cầu kinh nghiệm.</small>:<small>Cần tự đối chiếu kinh nghiệm. Hệ thống không suy ra số năm từ kỹ năng.</small>}
    {r.issues.length>0 && <p role="alert">{r.issues.join(' · ')}. Chưa thể kết luận về phần chưa đọc được.</p>}
    {r.criteria.map(c=><article key={c.id}>
      <small>{c.importance==='REQUIRED'?'Bắt buộc':'Ưu tiên'}{c.evidence.length>1 && ' · Có đề cập '+c.found+'/'+c.evidence.length+' · Cần ít nhất '+c.needed}</small>
      <h3>{c.wording.replace(/^\d+:\s*/,'').split('|').join(' · ')}</h3>
      {c.evidence.map(f=><div key={f.term}>
        <strong>{c.evidence.length>1 && f.term+' · '}{labels[f.status]}</strong>
        {f.source && <details><summary>Xem bằng chứng · {f.source.page?'Trang '+f.source.page+' · ':''}
          {f.source.section.replace(/^pdf-\d+-l(\d+)\.(\d+)/,'Dòng $1, phần $2').replace(/^docx-p(\d+)\.(\d+)/,'Đoạn $1, phần $2')}</summary>
          <blockquote>{f.source.text}</blockquote>
        </details>}
      </div>)}
    </article>)}
    {!r.criteria.length && <p>JD chưa có tiêu chí kỹ năng riêng.</p>}
    <small>Kết quả dựa trên nội dung đọc được. Thiếu dẫn chứng không đồng nghĩa với thiếu năng lực. Hãy kiểm tra trích dẫn gốc.</small>
  </div>
}

function Compare({job,terms,application,cv,jd}:Props){
  const [versions,setVersions]=useState<Version[]>([])
  const [choice,choose]=useState(cv||'')
  const [items,setItems]=useState<Item[]>()
  const [id,setId]=useState('')
  const [attempt,retry]=useState(0)
  const [error,fail]=useState('')
  const [result,show]=useState<Result>()
  const [busy,wait]=useState(false)
  const version=job?.version_id||jd
  const selected=versions.find(v=>v.version===choice)
  const waiting=selected?.parsing==='QUEUED'||selected?.parsing==='RUNNING'
  useEffect(()=>{
    if(!waiting)return
    let current=true
    const timer=window.setTimeout(()=>void request<Version[]>('/resumes')
      .then(rows=>{if(current)setVersions(rows.filter(v=>v.ready))})
      .catch(e=>{if(current)fail(e.message)}),1500)
    return ()=>{current=false;clearTimeout(timer)}
  },[versions,waiting])
  async function parse(v:Version){
    wait(true);fail('')
    try{
      await request('/resumes/change',{action:v.parsing==='FAILED'?'retry':'parse',id:v.id,rev:v.rev,version:v.version})
      setVersions((await request<Version[]>('/resumes')).filter(row=>row.ready))
    }catch(e){fail((e as Error).message)}
    finally{wait(false)}
  }
  useEffect(()=>{
    let active=true
    void Promise.all([api<Item[]>(application?'?application='+application:''),
      job?request<Version[]>('/resumes'):Promise.resolve([])]).then(([rows,library])=>{
        if(!active)return
        const available=library.filter(v=>v.ready)
        const selected=cv||available.find(v=>v.selected)?.version||available[0]?.version||''
        setVersions(available);choose(selected);setItems(rows)
        setId(rows.find(x=>application||x.resume_version_id===selected && x.job_version_id===version)?.id||'')
      }).catch(e=>{if(active)fail(e.message)})
    return ()=>{active=false}
  },[application,cv,job,version])
  useEffect(()=>{
    if(!id)return
    const control=new AbortController()
    let timer:number|undefined
    async function poll(){
      try{
        const row=await api<Result>('/'+id,undefined,control.signal)
        if(control.signal.aborted)return
        show(row)
        if(row.state==='RUNNING'||row.state==='QUEUED')timer=window.setTimeout(poll,1400)
      }catch(e){
        if(!control.signal.aborted){show(undefined);fail((e as Error).message)}
      }
    }
    void poll()
    return ()=>{control.abort();clearTimeout(timer)}
  },[id,attempt])
  async function run(revoke:boolean){
    if(revoke && !confirm('Thu hồi quyền đối chiếu cho cặp này và xóa kết quả?'))return
    wait(true);fail('')
    try{
      if(revoke){
        await api('/'+id+'/revoke',{})
        show(undefined);setItems(old=>old?.filter(x=>x.id!==id));setId('');wait(false);return
      }
      const next=await api<{id:string}>('',{resumeVersion:choice,jobVersion:version,application,policyVersion:job?'matching-1':undefined})
      show(undefined);setId(next.id);retry(a=>a+1);wait(false)
      if(job)setItems(await api<Item[]>(''))
    }catch(e){fail((e as Error).message);wait(false)}
  }
  return <>
    {job && <>
      <Conditions job={job}/>
      {versions.length>0?<label>CV để đối chiếu<select disabled={busy} value={choice} onChange={e=>{
        const value=e.target.value
        choose(value);show(undefined);fail('')
        setId(items?.find(x=>x.resume_version_id===value && x.job_version_id===version)?.id||'')
      }}>{versions.map(v=><option value={v.version} key={v.version}>{v.name} · v{v.version_no} · {v.original_name}</option>)}</select></label>
        :items && <a href="/candidate/">Thêm CV vào thư viện</a>}
      {waiting?<p role="status">Đang đọc CV…</p>:selected && selected.parsing!=='SUCCEEDED'?<>
        <p>Cần quyền đọc bản CV này, tách đoạn và gợi ý kỹ năng trong thư viện cá nhân. Sau đó bạn có thể cho phép đối chiếu riêng với JD.</p>
        <button disabled={busy} onClick={()=>void parse(selected)}>{selected.parsing==='FAILED'?'Thử đọc lại':'Đồng ý và đọc CV'}</button>
      </>:selected && <p>Đối chiếu các đoạn đã đọc với riêng JD v{job.version_no}. Công ty không xem được kết quả này. Có thể thu hồi tại thư viện CV.</p>}
    </>}
    {items && choice && (!job||selected?.parsing==='SUCCEEDED') && (!id || result?.state==='FAILED') && <button className="primary" disabled={busy} onClick={()=>void run(false)}>
      {result?.state==='FAILED'?'Thử lại đối chiếu':job?'Cho phép và đối chiếu':'Đối chiếu hồ sơ đã nộp'}</button>}
    {id && !error && (!result||['QUEUED','RUNNING'].includes(result.state)) && <p role="status">Đang đối chiếu hồ sơ…</p>}
    {result?.state==='FAILED' && <p role="alert">Chưa thể xử lý tài liệu. Bạn vẫn có thể xem hồ sơ và JD.</p>}
    {result?.state==='SUCCEEDED' && <Report result={result} terms={job||terms}/>}
    {job && id && <button disabled={busy} onClick={()=>void run(true)}>Thu hồi đối chiếu</button>}
    {error && <p role="alert">{error}</p>}
  </>
}

export function Match(props:Props){
  const [open,toggle]=useState(false)
  useEffect(()=>{
    function close(){toggle(false)}
    document.addEventListener('visibilitychange',close)
    return ()=>document.removeEventListener('visibilitychange',close)
  },[])
  return <section className="panel">
    <button aria-expanded={open} onClick={()=>toggle(!open)}>{open?'Đóng đối chiếu':props.job?'Đối chiếu CV với JD':'Phân tích theo quyền của đơn'}</button>
    {open && <Compare {...props}/>}
  </section>
}
