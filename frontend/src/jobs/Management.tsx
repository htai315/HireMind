import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowUpRight, Plus } from 'lucide-react'
import { api, date, label, review, state, type Desk, type Item, type Version } from './model'
import { Description, Options, Paging } from './JobContent'
import { ExperienceCheck } from './ExperienceCheck'
import { Editor } from './Editor'

const query=new URLSearchParams(location.search)
const id=query.get('id')
const events:Record<string,string>={submit:'Gửi duyệt',approve:'Công bố',return:'Trả sửa',reject:'Từ chối',withdraw:'Rút yêu cầu',
  pause:'Tạm dừng',resume:'Tiếp tục tuyển',close:'Đóng tin',extend:'Xin gia hạn',approve_extension:'Duyệt gia hạn',
  return_extension:'Trả yêu cầu gia hạn',reject_extension:'Từ chối gia hạn',withdraw_extension:'Rút gia hạn',
  restrict:'Đình chỉ',lift:'Gỡ đình chỉ',discard:'Xóa nháp'}

function Status({job}:{job:Item}) {
  return <div className="tags">
    {job.restricted && <span className="warn">Đình chỉ</span>}
    {job.state!=='DRAFT' && <span>{label(state,job.state)}</span>}
    {job.has_draft && <span>Có nháp</span>}
    {job.review_kind==='EXTEND'?<span>Chờ gia hạn đến {date(job.proposed_end)}</span>:
      job.version_no && <span>v{job.version_no} · {label(review,job.last_state)}</span>}
  </div>
}

export function Management(){
  const [data,set]=useState<Desk>()
  const [error,fail]=useState('')
  useEffect(()=>{
    const controller=new AbortController()
    api<Desk>('/manage?'+query,undefined,controller.signal).then(set).catch(e=>{if(!controller.signal.aborted)fail(e.message)})
    const restore=(e:PageTransitionEvent)=>{if(e.persisted)location.reload()}
    window.addEventListener('pageshow',restore)
    return ()=>{controller.abort();window.removeEventListener('pageshow',restore)}
  },[])
  if(error)return <section className="panel"><p role="alert">{error}</p><a href="/account/">Kiểm tra tài khoản và vai trò</a></section>
  if(!data)return <p>Đang mở danh sách…</p>
  const item=id?data.items[0]:undefined
  const versions=data.versions||[]
  const copy=query.has('copy')
  if(!data.admin && (query.has('new') || (item && (copy || (query.has('edit') && !item.restricted && !item.review && item.state!=='CLOSED'))))){
    const initial=copy?(versions.find(v=>v.id===item?.current_version_id)??versions[0]):data.draft??versions[0]
    return <Editor item={item} initial={initial} copy={copy}/>
  }
  if(item)return <Detail item={item} data={data} versions={versions}/>
  return <>
    <div className="spread"><h1>{data.admin?'Duyệt tin tuyển dụng':'Tin tuyển dụng'}</h1>
      {!data.admin && <a className="primary" href="?new=1"><Plus/>Tạo tin</a>}</div>
    <div className="spread"><h2>{data.admin?'Hàng chờ và lịch sử':'Tin của công ty'}</h2>
      <select aria-label="Lọc tin" value={query.get('filter')||'ALL'} onChange={e=>location.assign('?filter='+e.target.value)}>
        <Options values={{ALL:'Tất cả tin',PENDING:'Chờ duyệt',PUBLISH:'Chờ công bố',EXTEND:'Chờ gia hạn',RESTRICTED:'Đình chỉ',...state}}/>
      </select></div>
    {data.items.map(j=><a className="panel result" key={j.id} href={'?id='+j.id}>
      <div className="spread"><b>{j.company}</b><ArrowUpRight/></div>
      <h3>{j.title}</h3><Status job={j}/><small>Hạn nhận {date(j.closes_at||j.proposed_end)}</small>
    </a>)}
    {!data.items.length && <div className="panel empty">Chưa có tin trong danh sách này.</div>}
    <Paging more={data.more}/>
  </>
}

function Detail({item:j,data,versions}:{item:Item;data:Desk;versions:Version[]}) {
  const current=versions.find(v=>v.id===j.current_version_id)
  const [active,pick]=useState(j.review_version??versions[0]?.id)
  const version=versions.find(v=>v.id===active)
  const [compare,toggle]=useState(false)
  const [reason,explain]=useState('')
  const [end,until]=useState('')
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  const open=!j.restricted && j.state!=='CLOSED'
  const extension=j.review_kind==='EXTEND'
  const decision=data.admin && data.permissions.includes(extension?'JOB_EXTEND':'JOB_REVIEW')
  const needsReason=data.admin && ((!!j.review && decision) || (current && data.permissions.includes('JOB_RESTRICT')))
  async function act(action:string) {
    if(['close','withdraw','discard','restrict','approve'].includes(action) && !confirm('Xác nhận '+label(events,action).toLowerCase()+'?'))return
    wait(true);fail('')
    try {
      await api('/manage',{id:j.id,expectedRev:j.rev,review:j.review,action,reason,end:action==='extend'&&end?new Date(end).toISOString():null})
      if(action==='discard' && !versions.length)location.replace('/jobs/manage/')
      else location.reload()
    } catch(e){fail((e as Error).message);wait(false)}
  }
  const button=(action:string,name?:string)=><button className={['approve','resume'].includes(action)?'primary':
    ['close','restrict','discard'].includes(action)?'danger':''} disabled={busy} onClick={()=>void act(action)}>
      {name||events[action]}</button>
  const duplicate=version?.mandatory.split('\n').some(s=>version.preferred.toLowerCase().split('\n').includes(s.toLowerCase()))
  return <section>
    <a href="/jobs/manage/"><ArrowLeft/>Danh sách tin</a>
    <h1>{j.title}</h1><div className="spread"><b>{j.company}</b><Status job={j}/></div>
    <div className="panel">
      {!j.eligible && <p role="alert">Công ty hoặc người phụ trách không còn đủ điều kiện tuyển.</p>}
      {j.restricted && <p>Đang đình chỉ riêng tin này. Gỡ đình chỉ vẫn giữ hạn nhận ban đầu.</p>}
      {data.admin && version && <>
        <p>Đối chiếu vị trí, kinh nghiệm, mức sàn, lịch hiện diện và hạn nhận trước khi quyết định.</p>
        {duplicate && <p role="alert">Có yêu cầu trùng giữa bắt buộc và ưu tiên.</p>}
        {version && <ExperienceCheck draft={version}/>}
        {j.review && !extension && ['PAUSED','EXPIRED'].includes(j.state) && <p>Chỉ có thể công bố khi tin đang nhận hồ sơ. Hãy trả sửa hoặc từ chối nếu cần.</p>}
      </>}
      {needsReason && <label>Lý do quyết định<input value={reason} maxLength={500} onChange={e=>explain(e.target.value)}
        placeholder="Bắt buộc khi trả sửa, từ chối, đình chỉ hoặc gỡ đình chỉ"/></label>}
      <div className="row">
        {!data.admin && <>
          {current && <a href={'/applications/?job='+j.id}>Hồ sơ đã nhận</a>}
          {open && !j.review && <a className="primary" href={'?id='+j.id+'&edit=1'}>{j.has_draft?'Mở nháp':'Sửa tin'}</a>}
          {j.has_draft && open && !j.review && button('discard')}
          {open && j.review && button('withdraw')}
          {open && j.state==='OPEN' && button('pause')}
          {open && j.state==='PAUSED' && button('resume')}
          {open && current && button('close')}
          {versions.length>0 && <a href={'?id='+j.id+'&copy=1'}>Sao chép</a>}
        </>}
        {decision && j.review && open && (active===j.review_version?<>
          {j.eligible && (extension || ['DRAFT','OPEN'].includes(j.state)) && button('approve',extension?'Duyệt gia hạn':'Duyệt công bố')}
          {button('return')}{button('reject')}
        </>:<button onClick={()=>pick(j.review_version!)}>Xem bản chờ duyệt</button>)}
        {data.admin && current && data.permissions.includes('JOB_RESTRICT') && button(j.restricted?'lift':'restrict')}
      </div>
      {open && current && !data.admin && !j.review && <details><summary>Gia hạn nhận hồ sơ</summary>
        <label>Hạn mới<input type="datetime-local" value={end} onChange={e=>until(e.target.value)}/></label>{button('extend')}</details>}
      {error && <p role="alert">{error}</p>}
    </div>
    {version && <>
      <div className="spread">
        <select value={active} aria-label="Phiên bản JD" onChange={e=>pick(e.target.value)}>
          {versions.map(v=><option key={v.id} value={v.id}>v{v.version_no} · {v.id===current?.id?'Bản công bố':label(review,v.state)}</option>)}
        </select>
        {current && active!==current.id && <button onClick={()=>toggle(!compare)}>{compare?'Ẩn so sánh':'So sánh với bản công bố'}</button>}
      </div>
      <div className={compare && current && active!==current.id?'comparison':''}>
        {compare && current && active!==current.id && <section><h3>Bản công bố · v{current.version_no}</h3><Description d={current} end={j.closes_at}/></section>}
        <section><h3>Bản đang xem · v{version.version_no}</h3><Description d={version} end={version.id===current?.id?j.closes_at:null}/></section>
      </div>
    </>}
    {!!data.events?.length && <article className="panel"><h2>Nhật ký tin</h2>
      {data.events.map((e,i)=><p key={i}><small>{date(e.created_at)}</small> · {label(events,e.event_type)}
        {e.reason && <strong> · {e.reason}</strong>}</p>)}</article>}
  </section>
}
