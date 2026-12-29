import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowUpRight, BriefcaseBusiness, MapPin, Search, SlidersHorizontal } from 'lucide-react'
import { api, basis, date, employment, label, level, mode, period, salary, type Job } from './model'
import { Management } from './Management'
import { Actions, Evidence, Preferences, ResultInfo, type Results, type Settings } from './Discovery'
import { Apply } from '../applications/Apply'
import { Match } from '../matching/Match'
import { Applications } from '../applications/Applications'
import { Description, Options, Paging } from './JobContent'
import './jobs.css'

const params=new URLSearchParams(location.search)
const id=params.get('id')
const manage=location.pathname.includes('/manage')
const inbox=location.pathname.startsWith('/applications')
const back=new URLSearchParams(params)
back.delete('id')
export function JobsPage() {
  return <>
    <title>{inbox?'Đơn ứng tuyển':manage?'Quản lý tin':'Tìm việc'} · HireMind</title>
    <header><nav><a className="brand" href="/"><img src="/mark.svg" alt=""/>HireMind</a>
      <a href="/jobs/" aria-current={!manage?'page':undefined}>Tìm việc</a>
      <a href="/account/">Tài khoản</a></nav></header>
    <main>{inbox?<Applications/>:manage?<Management/>:<PublicJobs/>}</main>
  </>
}

function Filters() {
  const [expanded,toggle]=useState(false)
  const applied=['skill','position','work_mode','level','noOffice','minimum','employment','company','office','allowed'].filter(k=>params.has(k)).length
  const field=(name:string,title:string,items:Record<string,string>)=><label>{title}
    <select name={name} defaultValue={params.get(name)||''}><option value="">Tất cả</option><Options values={items}/></select></label>
  const input=(name:string,title:string,example:string)=><label>{title}<input name={name} defaultValue={params.get(name)||''}
    maxLength={160} placeholder={example}/></label>
  return <aside className={'panel filters'+(expanded?' expanded':'')}>
    <div className="mobileFilters">
      <button type="button" aria-expanded={expanded} onClick={()=>toggle(!expanded)}><SlidersHorizontal/>
        {expanded?'Ẩn bộ lọc':'Bộ lọc'}{applied>0?' ('+applied+')':''}</button>
      {applied>0 && <a href="/jobs/">Đặt lại</a>}
    </div>
    <div className="spread"><h2><SlidersHorizontal/> Bộ lọc</h2><a href="/jobs/">Đặt lại</a></div>
    {input('skill','Kỹ năng','Ví dụ Java')}
    {input('position','Vị trí','Ví dụ Backend')}
    {field('work_mode','Hình thức',mode)}{field('level','Cấp bậc',level)}
    <label className="check"><input type="checkbox" name="noOffice" value="true" defaultChecked={params.has('noOffice')}/>Không đến văn phòng</label>
    <label>Lương tối thiểu (VND)<input name="minimum" type="number" min="1" placeholder="15000000" defaultValue={params.get('minimum')||''}/></label>
    <div className="pair"><label>Cơ sở<select name="basis" defaultValue={params.get('basis')||'GROSS'}><Options values={basis}/></select></label>
      <label>Chu kỳ<select name="period" defaultValue={params.get('period')||'MONTH'}><Options values={period}/></select></label></div>
    <label className="check"><input type="checkbox" name="uncertain" value="true" defaultChecked={params.has('uncertain')}/>Xem thêm mức lương chưa rõ</label>
    <small>So theo mức sàn cùng cơ sở và chu kỳ khi nhập lương tối thiểu.</small>
    <details open={['company','employment','office','allowed'].some(k=>params.get(k))}><summary>Thêm điều kiện</summary>
      {field('employment','Loại việc',employment)}{input('company','Công ty','Tên công ty')}
      {input('office','Văn phòng','Địa điểm')}{input('allowed','Được làm từ','Khu vực')}</details>
    <button className="primary">Áp dụng bộ lọc</button>
  </aside>
}

function PublicJobs() {
  const [result,setResult]=useState<Results>()
  const [settings,configure]=useState<Settings>({})
  const [revision,refresh]=useState(0)
  const [method,select]=useState(params.get('mode')||'keyword')
  const [job,setJob]=useState<Job>()
  const [error,setError]=useState('')
  useEffect(()=>{
    let pending:AbortController|undefined
    function load(){
      pending?.abort()
      if(document.hidden){
        if(!id){configure({});setResult(undefined)}
        return
      }
      const controller=new AbortController()
      pending=controller
      if(!id)void api<Settings>('/discovery',undefined,controller.signal)
        .then(s=>{if(!controller.signal.aborted)configure(s)})
        .catch(()=>{if(!controller.signal.aborted)configure({})})
      void (id?api<Job>('/'+encodeURIComponent(id),undefined,controller.signal).then(setJob):
        api<Results>(location.search,undefined,controller.signal).then(r=>{if(!controller.signal.aborted)setResult(r)}))
        .then(()=>{if(!controller.signal.aborted)setError('')})
        .catch(e=>{if(!controller.signal.aborted){setError(e.message);setJob(undefined);setResult(undefined)}})
    }
    load()
    document.addEventListener('visibilitychange',load)
    return ()=>{pending?.abort();document.removeEventListener('visibilitychange',load)}
  },[revision])
  function reload(){refresh(r=>r+1)}
  if(id)return <section className="detail"><a href={'/jobs/?'+back}><ArrowLeft/>Danh sách tin</a>
    {error?<p role="alert">{error}</p>:job?<><div className="spread"><h1>{job.company}</h1><span>JD v{job.version_no}</span></div>
    <Description d={job} end={job.closes_at}/><Apply job={job}/><Match job={job}/>{job.about && <article className="panel"><h2>Về công ty</h2><p>{job.about}</p></article>}</>:<p>Đang mở tin…</p>}</section>
  return <form className="search" onSubmit={e=>{
    e.preventDefault()
    const query=new URLSearchParams()
    new FormData(e.currentTarget).forEach((v,k)=>{if(String(v).trim()) query.set(k,String(v).trim())})
    if(!query.has('minimum')) for(const k of ['period','basis','uncertain'])query.delete(k)
    location.assign('/jobs/?'+query)
  }}>
    <section className="hero">
      <h1>Tìm việc làm</h1>
      <div className="methods">
        <label>Cách tìm<select name="mode" value={method} onChange={e=>select(e.target.value)}>
          <option value="keyword">Từ khóa</option><option value="hybrid">Từ khóa và ngữ nghĩa</option>
          {(settings.grant||method==='personal') && <option value="personal">Theo hồ sơ của tôi</option>}
        </select></label>
        {method!=='keyword' && <label className="check"><input type="checkbox" name="rerank" value="off"
          defaultChecked={params.get('rerank')==='off'}/>Bỏ qua xếp hạng lại</label>}
        {params.has('saved') && <input type="hidden" name="saved" value="true"/>}
      </div>
      <div className="bar"><label><Search/><input type="search" aria-label="Từ khóa" placeholder="Vị trí, công nghệ hoặc công ty"
        name="q" maxLength={160} defaultValue={params.get('q')||''}/></label>
        <label><MapPin/><input name="location" aria-label="Địa điểm" placeholder="Địa điểm" maxLength={160} defaultValue={params.get('location')||''}/></label>
        <button className="primary">Tìm việc</button></div>
    </section>
    <Preferences settings={settings} refresh={reload}/>
    <div className="columns"><Filters/>
      <section><div className="spread">
        <h2>{params.has('saved')?'Việc đã lưu':params.get('mode')==='personal'?'Gợi ý cho tôi':'Việc đang tuyển'}</h2>
        <select name="sort" aria-label="Sắp xếp" defaultValue={params.get('sort')||'relevant'} onChange={e=>e.currentTarget.form?.requestSubmit()}>
          <option value="relevant">Liên quan nhất</option><option value="new">Mới nhất</option>
          {params.has('minimum') && <option value="salary">Mức sàn cao nhất</option>}</select>
      </div>
      {error?<p role="alert">{error}</p>:!result?<p>Đang tìm việc…</p>:<>
        <ResultInfo data={result}/>
        {result.items.length===0 && <article className="panel empty"><BriefcaseBusiness/>
          <h3>{params.size?'Chưa tìm thấy việc phù hợp':'Chưa có tin đang tuyển'}</h3>
          {params.size>0 && <a href="/jobs/">Xem tất cả việc đang tuyển</a>}</article>}
        {result.items.map(item=>{
          const query=new URLSearchParams(params)
          query.set('id',item.id)
          return <article key={item.id} className="panel job-hit"><a className="result" href={'?'+query}>
            <div className="spread"><b>{item.company}</b><ArrowUpRight/></div>
            <h3>{item.title}</h3><strong className="money">{salary(item)}</strong>
            {params.has('minimum') && (!item.floor_vnd || !item.basis) && <small>Chưa đủ dữ liệu để xác nhận mức tối thiểu</small>}
            <div className="tags"><span>{label(mode,item.work_mode)}</span><span>{label(level,item.level)}</span><span>{label(employment,item.employment)}</span></div>
            <div className="spread"><span><MapPin/> {item.office||item.allowed}</span><small>Hạn {date(item.closes_at)}</small></div>
          </a>
          <Evidence hit={item} personal={params.get('mode')==='personal'}/>
          <Actions settings={settings} refresh={reload} hit={item}/>
          </article>
        })}<Paging more={result.more}/>
      </>}
      </section></div>
  </form>
}
