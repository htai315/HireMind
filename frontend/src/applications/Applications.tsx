import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowUpRight, FileText } from 'lucide-react'
import { Description, Paging } from '../jobs/JobContent'
import { date } from '../jobs/model'
import { Workflow, type WorkflowData } from './Workflow'
import { Calendar, Interviews, type Slot } from './Interviews'
import { Offers, OfferCases, type OfferData } from './Offers'
import { Inbox } from './Inbox'
import { Match } from '../matching/Match'
import { applications, consentText, policy, root } from './api'

type Row={id:string;company:string;title:string;cv_number:number;jd_number:number;state:string;created_at:string;closed_at?:string}
type Detail=Row & WorkflowData & OfferData & {resume_version_id:string;email:string;phone:string|null;cover_letter:string|null;original_name:string;allowed:boolean
  interviews:Slot[];grant_id?:string;confirmed_at:string;history:{seq:number;created_at:string;public_message:string}[]}
type List={role:string;items:Row[];more:boolean}
const query=new URLSearchParams(location.search)
const id=query.get('id')
const closed=query.get('closed')==='1'
const stages:Record<string,string>={APPLIED:'Đã nộp',REVIEWING:'Đang xem xét',SHORTLISTED:'Qua hồ sơ',
  INTERVIEW_SCHEDULED:'Đã hẹn phỏng vấn',INTERVIEWED:'Đã phỏng vấn',OFFERED:'Đã gửi đề nghị',
  OFFER_REVIEW:'Chờ xem xét lại',OFFER_ACCEPTED:'Chờ xác nhận tuyển'}
const states:Record<string,string>={...stages,REJECTED:'Đã từ chối',WITHDRAWN:'Đã rút',
  OFFER_DECLINED:'Đã từ chối đề nghị',CANCELLED_AFTER_ACCEPTANCE:'Đã hủy sau nhận lời',HIRED:'Đã tuyển'}
const status=(value:string)=>states[value]||value
function card(row:Row){
  return <a className="panel result" key={row.id} href={'?id='+row.id}>
    <div className="spread"><b>{row.company}</b><ArrowUpRight/></div>
    <h3>{row.title}</h3>
    <div className="tags"><span>{status(row.state)}</span><span>JD v{row.jd_number}</span><span>CV v{row.cv_number}</span></div>
    <small>{date(row.created_at)} · Mã đơn {row.id}</small>
  </a>
}

export function Applications(){
  if(query.has('notifications'))return <Inbox/>
  if(query.has('offer-cases'))return <OfferCases/>
  return query.has('calendar')?<Calendar/>:<ApplicationView/>
}

function ApplicationView(){
  const [list,setList]=useState<List>()
  const [item,setItem]=useState<Detail>()
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  const [preview,show]=useState(false)
  const [board,toggle]=useState(false)
  useEffect(()=>{
    let active:AbortController|undefined
    function reload(){
      active?.abort()
      const controller=new AbortController()
      active=controller
      if(document.hidden){show(false);setList(undefined);setItem(undefined);return}
      const request=id?applications<Detail>('/'+encodeURIComponent(id),undefined,undefined,controller.signal).then(setItem):
        applications<List>((closed?'/closed':'')+location.search,undefined,undefined,controller.signal).then(setList)
      void request.then(()=>fail('')).catch(e=>{if(!controller.signal.aborted){setList(undefined);setItem(undefined);fail(e.message)}})
    }
    reload()
    document.addEventListener('visibilitychange',reload)
    window.addEventListener('pageshow',reload)
    return ()=>{active?.abort();document.removeEventListener('visibilitychange',reload);window.removeEventListener('pageshow',reload)}
  },[])
  async function change(d:Detail){
    if(!confirm(d.allowed?'Thu hồi quyền phân tích cho đơn này? Đơn vẫn còn hiệu lực.':consentText))return
    wait(true);fail('')
    try {
      await applications('/'+d.id+'/consent',{allowed:!d.allowed,grantId:d.grant_id,policyVersion:policy,jobVersionId:d.effective_version_id})
      location.reload()
    } catch(e){fail((e as Error).message);wait(false)}
  }
  return <section className="detail">
    <a href={id?'/applications/':'/account/'}><ArrowLeft/>{id?'Danh sách đơn':'Tài khoản'}</a>
    {error && <p role="alert">{error}</p>}
    {!list && !item && !error && <p>Đang mở đơn…</p>}
    {list && <>
      <div className="row"><a href="?calendar=1">Lịch phỏng vấn</a><a href="?notifications=1">Thông báo</a></div>
      <div className="spread"><h1>{list.role==='CANDIDATE'?'Đơn đã gửi':closed?'Đơn đã kết thúc':'Hồ sơ đã nhận'}</h1>
        {!closed && <select aria-label="Lọc trạng thái" defaultValue={query.get('state')||''} onChange={e=>{
          const p=new URLSearchParams(query);p.delete('page');p.set('state',e.target.value);location.assign('?'+p)
        }}><option value="">Tất cả</option>{Object.entries(list.role==='CANDIDATE'?states:stages).map(([key,name])=>
          <option key={key} value={key}>{name}</option>)}</select>}</div>
      {list.role==='RECRUITER' && <div className="panel">
        <div className="spread">
          <a href={'?closed='+(closed?'0':'1')+(query.has('job')?'&job='+encodeURIComponent(query.get('job')!):'')}>
            {closed?'Đơn đang xử lý':'Đơn đã kết thúc'}</a>
          {!closed && <button onClick={()=>toggle(!board)}>{board?'Danh sách':'Bảng Kanban'}</button>}
        </div>
        {!closed && <form className="row">
          {['job','state','resume'].map(k=>query.has(k) && <input key={k} type="hidden" name={k} value={query.get(k)!}/>)}
          <label>Mã đơn<input name="code" maxLength={36} defaultValue={query.get('code')||''}/></label>
          <label>Ngày nộp (giờ Việt Nam)<input type="date" name="day" defaultValue={query.get('day')||''}/></label>
          <button>Lọc</button>
        </form>}
      </div>}
      {(query.has('resume')||query.has('job')) && <p><a href="/applications/">Xem tất cả đơn</a></p>}
      {!list.items.length && <div className="panel empty"><FileText/><h3>Chưa có đơn trong danh sách này</h3>
        {list.role==='CANDIDATE' && <a href="/jobs/">Tìm việc</a>}</div>}
      {closed?list.items.map(row=><article key={row.id} className="panel">
        <strong>{status(row.state)} · {row.title}</strong>
        <p>{date(row.created_at)} → {date(row.closed_at!)}</p><small>Mã đơn {row.id}</small>
      </article>):board?<div className="kanban">{Object.entries(stages).map(([key,name])=>{
        const rows=list.items.filter(r=>r.state===key)
        return <section key={key}><h3>{name} · {rows.length}</h3>{rows.map(card)}</section>
      })}</div>:list.items.map(card)}
      <Paging more={list.more}/>
    </>}
    {item && <>
      <h1>{item.title}</h1>
      <Offers key={'offers-'+item.id+'-'+item.rev} d={item}/>
      <Interviews key={item.id+'-'+item.rev} d={item}/>
      <div className="panel apply">
        <div className="spread"><h2>{item.company}</h2><strong className="money">{status(item.state)}</strong></div>
        <small>Mã đơn {item.id}</small>
        <p>Xác nhận lúc {date(item.confirmed_at)} · JD v{item.jd_number} · CV v{item.cv_number}</p>
        <h3>Thông tin đã gửi</h3>
        <p>{item.email}{item.phone && ' · '+item.phone}</p>
        {item.cover_letter && <p>{item.cover_letter}</p>}
        <p>{item.original_name}</p>
        <button onClick={()=>show(!preview)}><FileText/>{preview?'Ẩn CV':'Xem CV đã nộp'}</button>
        {preview && <iframe title="CV đã nộp" src={root+'/'+item.id+'/preview'}/>}
        <details><summary>JD lúc nộp · v{item.jd_number}</summary><Description d={item.jd}/></details>
        <h3>Quyền AI của công ty</h3>
        <p>{item.allowed?'Đã cho phép phân tích riêng đơn này.':'Không cho phép phân tích bằng AI.'}</p>
        {item.role==='CANDIDATE' && (item.allowed||item.can_grant) && <>
          <small>Thu hồi sẽ xóa kết quả đối chiếu của công ty. Đơn vẫn giữ nguyên trạng thái.</small>
          <button disabled={busy} onClick={()=>void change(item)}>{item.allowed?'Thu hồi quyền phân tích':'Cho phép phân tích đơn này'}</button>
        </>}
      </div>
      {item.role==='RECRUITER' && item.allowed && <Match key={item.effective_version_id} application={item.id}
        terms={item.effective||item.jd} cv={item.resume_version_id} jd={item.effective_version_id}/>}
      <Workflow key={item.id+'-'+item.rev} d={item}/>
      <article className="panel"><h2>Lịch sử đơn</h2>{item.history.map(h=><p key={h.seq}>{date(h.created_at)} · {h.public_message}</p>)}</article>
    </>}
  </section>
}
