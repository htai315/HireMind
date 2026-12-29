import { useEffect, useState, type FormEvent } from 'react'
import { FileText, Send } from 'lucide-react'
import { applications, root } from './api'
import type { WorkflowData } from './Workflow'
import './offers.css'

type Offer={id:string;rev:number;state:string;version_no:number;position:string;location:string;compensation:string;
  conditions:string;start_date:string;expires_at:string;jd_id:string;jd_number:number;letter_id?:string;letter_name?:string;reason?:string}
type Request={id:string;rev:number;mine:boolean;proposer:string;reason:string;state:string;reply?:string;
  due_at:string;withdrawal_requested_at?:string;resolution?:string}
export type OfferData={offers:Offer[];cancellations:Request[];quota?:{headcount:number;hired:number}}
type Application=WorkflowData & OfferData & {email:string;company:string}
const states:Record<string,string>={DRAFT:'Bản nháp',SENT:'Đang chờ phản hồi',ACCEPTED:'Đã nhận lời',
  DECLINED:'Đã từ chối',REVOKED:'Đã thu hồi',EXPIRED:'Đã hết hạn',PENDING:'Đang chờ xử lý',
  UNDER_REVIEW:'Hỗ trợ đang xác minh',CONFIRMED:'Đã đồng ý hủy',WITHDRAWN:'Đã rút yêu cầu',RESOLVED:'Đã xác minh'}
const zone=Intl.DateTimeFormat().resolvedOptions().timeZone
function time(value:string){return new Date(value).toLocaleString('vi-VN',{dateStyle:'short',timeStyle:'short'})+' · '+zone}
function local(value:string){
  const d=new Date(value)
  return new Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().slice(0,16)
}
function terms(o:Offer){
  return {position:o.position,location:o.location,compensation:o.compensation,conditions:o.conditions,startDate:o.start_date}
}
type Run=(work:()=>Promise<unknown>,closed?:boolean)=>void
function Editor({d,draft,run}:{d:Application;draft?:Offer;run:Run}){
  function save(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    const form=new FormData(e.currentTarget)
    const file=form.get('letter')
    if(file instanceof File && file.size>10*1024*1024){
      run(async()=>{throw new Error('Thư mời vượt quá 10 MB. Hãy chọn tệp nhỏ hơn.')})
      return
    }
    const data={expectedApplicationRev:d.rev,effectiveJobVersionId:d.effective_version_id,
      terms:Object.fromEntries(['position','location','compensation','conditions','startDate'].map(k=>[k,form.get(k)])),
      expiresAt:new Date(String(form.get('expiresAt'))).toISOString(),letterId:form.has('remove')?null:draft?.letter_id}
    run(async()=>{
      const body=new FormData()
      body.append('data',new Blob([JSON.stringify(data)],{type:'application/json'}))
      if(file instanceof File && file.name)body.append('file',file)
      const res=await fetch(root+'/'+d.id+'/offers/draft',{method:'POST',headers:{'X-HM-Request':'1'},body})
      if(res.status===413)throw new Error('Thư mời quá lớn. Hãy chọn tệp tối đa 10 MB.')
      if(!res.ok)throw new Error((await res.json().catch(()=>null))?.message||'Không lưu được đề nghị. Hãy kiểm tra tệp đính kèm.')
    })
  }
  return <details><summary>{draft?'Sửa bản nháp':d.offers.length?'Soạn đề nghị mới':'Tạo đề nghị nhận việc'}</summary>
    <form onSubmit={save}>
      <p>Người nhận · {d.email}</p>
      <label>Vị trí nhận việc<input name="position" required maxLength={200} defaultValue={draft?.position||(d.effective||d.jd).position}/></label>
      <label>Nơi làm việc<input name="location" required maxLength={300} defaultValue={draft?.location}/></label>
      <label>Lương và quyền lợi<textarea name="compensation" required maxLength={500} defaultValue={draft?.compensation}/></label>
      <label>Điều kiện nhận việc<textarea name="conditions" required rows={4} maxLength={4000} defaultValue={draft?.conditions}/></label>
      <div className="row">
        <label>Ngày bắt đầu làm<input type="date" name="startDate" required defaultValue={draft?.start_date}/></label>
        <label>Hạn nhận lời<input type="datetime-local" name="expiresAt" required defaultValue={draft?local(draft.expires_at):''}/></label>
      </div>
      <small>Múi giờ · {zone}</small>
      <label>Thư mời PDF hoặc DOCX<input type="file" name="letter" accept=".pdf,.docx"/></label>
      <small>Tối đa 10 MB. Chọn tệp mới để thay thư đang có.</small>
      {draft?.letter_id && <label className="check"><input type="checkbox" name="remove"/>Bỏ thư đã đính kèm</label>}
      <button className="primary">Lưu và xem trước</button>
    </form>
  </details>
}

function Summary({offer:o,d}:{offer:Offer;d:Application}){
  const [open,show]=useState(false)
  return <>
    <div className="spread"><b>Bản {o.version_no} · JD v{o.jd_number}</b><span>{states[o.state]}</span></div>
    <h3>{o.position}</h3>
    <dl>
      <dt>Nơi làm việc</dt><dd>{o.location}</dd>
      <dt>Ngày bắt đầu</dt><dd>{o.start_date.split('-').reverse().join('/')}</dd>
      <dt>Đãi ngộ</dt><dd>{o.compensation}</dd>
      <dt>Điều kiện</dt><dd>{o.conditions}</dd>
      <dt>Hạn trả lời</dt><dd>{time(o.expires_at)}</dd>
    </dl>
    {o.reason && <p>Lý do · {o.reason}</p>}
    {o.letter_id && d.can_grant && <button onClick={()=>show(!open)}><FileText/>{open?'Đóng thư':'Xem thư '+o.letter_name}</button>}
    {open && d.can_grant && <iframe title="Thư mời nhận việc" src={root+'/'+d.id+'/offers/'+o.id+'/letter'}/>}
  </>
}

function Reason({label,submit}:{label:string;submit:(reason:string)=>void}){
  return <details><summary>{label}</summary>
    <form onSubmit={e=>{
      e.preventDefault()
      if(confirm('Xác nhận thao tác này?'))submit(String(new FormData(e.currentTarget).get('reason')))
    }}>
      <label>Lý do gửi bên còn lại<textarea required name="reason" maxLength={1000}/></label>
      <button className="danger">Xác nhận · {label}</button>
    </form>
  </details>
}

export function Offers({d}:{d:Application}){
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  const [now,tick]=useState(Date.now)
  const [key]=useState(()=>crypto.randomUUID())
  const current=d.offers[0]
  const candidate=d.role==='CANDIDATE'
  const canDraft=!candidate && ['SHORTLISTED','INTERVIEWED','OFFER_REVIEW'].includes(d.state)
  const active=d.cancellations.find(r=>['PENDING','UNDER_REVIEW'].includes(r.state))
  const draft=current?.state==='DRAFT'?current:undefined
  useEffect(()=>{
    if(!current)return
    const timer=setInterval(()=>tick(Date.now()),5000)
    return ()=>clearInterval(timer)
  },[current])
  if(!canDraft && !current)return null
  const run:Run=(work,closed=false)=>{
    if(busy)return
    wait(true);fail('')
    void work().then(()=>closed?location.replace('/applications/?closed=1&job='+d.job_id):location.reload())
      .catch(e=>{fail((e as Error).message);wait(false)})
  }
  const post=(path:string,body:object,closed=false)=>run(()=>applications('/'+d.id+path,{expectedApplicationRev:d.rev,...body},key),closed)
  const path='/offers/'+current?.id
  const expectedOfferRev=current?.rev
  const expired=current && Date.parse(current.expires_at)<=now
  const reply=(decision:string,reason?:string)=>active && post('/cancellations/'+active.id+'/response',
    {decision,reason,expectedRequestRev:active.rev},!candidate && decision==='CONFIRM')
  return <section className="panel apply offer">
    <h2>Đề nghị nhận việc</h2>
    {error && <p role="alert">{error} <a href={'?id='+d.id}>Tải lại đơn</a></p>}
    {d.quota && <p>Đã tuyển {d.quota.hired}/{d.quota.headcount} · {d.quota.hired>=d.quota.headcount?'Đã đủ chỉ tiêu, hãy kiểm tra trước khi tiếp tục.':'Theo tin hiện tại'}</p>}
    <fieldset disabled={busy}>
      {canDraft && <Editor d={d} draft={draft} run={run}/>}
      {current && <div className="offer-body"><Summary offer={current} d={d}/></div>}
      {draft && canDraft && <>
        <p>Gửi cho <b>{d.email}</b>. Sau khi gửi, các điều khoản và thư đính kèm sẽ được khóa.</p>
        {draft.jd_id!==d.effective_version_id?<p role="alert">JD áp dụng đã thay đổi. Hãy kiểm tra rồi lưu lại bản nháp.</p>:
          expired?<p>Hãy chọn lại hạn nhận lời.</p>:<button className="primary" onClick={()=>{
            if(confirm('Gửi đúng bản đang xem cho '+d.email+'?'))post('/offers',{effectiveJobVersionId:draft.jd_id,
              terms:terms(draft),letterId:draft.letter_id,expiresAt:draft.expires_at})
          }}><Send/>Gửi đề nghị</button>}
      </>}
      {current?.state==='SENT' && (expired?<p>Đã qua hạn phản hồi. <a href={'?id='+d.id}>Cập nhật đơn</a></p>:
        d.can_grant && (candidate?<div className="row">
          <button className="primary" onClick={()=>{
            if(confirm('Nhận lời theo đúng điều khoản của bản '+current.version_no+'?'))post(path+'/response',{expectedOfferRev,decision:'ACCEPT'})
          }}>Chấp nhận đề nghị</button>
          <button className="danger" onClick={()=>{
            if(confirm('Từ chối sẽ kết thúc đơn và bạn không thể nộp lại cùng tin. Tiếp tục?'))post(path+'/response',{expectedOfferRev,decision:'DECLINE'})
          }}>Từ chối đề nghị</button></div>:
          <Reason label="Thu hồi đề nghị" submit={reason=>post(path+'/revoke',{expectedOfferRev,reason})}/>))}
      {d.state==='OFFER_REVIEW' && <p>Đề nghị trước đã mất hiệu lực. {candidate?'Bạn có thể rút đơn hoặc chờ bản mới.':'Bạn có thể gửi bản mới hoặc dừng xét hồ sơ.'}</p>}
      {d.state==='OFFER_ACCEPTED' && d.can_grant && !active && <>
        <p>Ứng viên đã nhận lời. Cần công ty xác nhận để hoàn tất tuyển dụng.</p>
        {!candidate && <button className="primary" onClick={()=>{
          if(confirm('Xác nhận đã tuyển và kết thúc quyền xem đơn?'))post('/hire',{expectedOfferRev,offerId:current?.id},true)
        }}>Xác nhận đã tuyển</button>}
        <Reason label="Yêu cầu hủy sau nhận lời" submit={reason=>post(path+'/cancellations',{expectedOfferRev,reason})}/>
      </>}
      {d.cancellations.map(r=><div className="offer-body" key={r.id}>
        <b>Hủy sau nhận lời · {states[r.state]}</b>
        <p>{r.proposer==='CANDIDATE'?'Ứng viên':'Công ty'} · {r.reason}</p>
        {r.reply && <p>Ý kiến phản đối · {r.reply}</p>}
        {r.resolution && <p>{r.resolution==='CANCEL'?'Đã hủy thỏa thuận':'Giữ thỏa thuận'}</p>}
        {r===active && d.can_grant && <>
          <p>Tạm dừng xác nhận tuyển. {r.state==='PENDING'?'Hạn phản hồi · '+time(r.due_at):'Đang xác minh với hai bên.'}</p>
          {r.mine && !r.withdrawal_requested_at && <button onClick={()=>{if(confirm('Rút yêu cầu hủy?'))reply('WITHDRAW')}}>Rút yêu cầu hủy</button>}
          {r.withdrawal_requested_at && <p>Đang xác minh việc rút yêu cầu.</p>}
          {r.proposer!==d.role && r.state==='PENDING' && <><button className="danger" onClick={()=>{
            if(confirm('Đồng ý hủy và kết thúc đơn?'))reply('CONFIRM')
          }}>Đồng ý hủy</button><Reason label="Phản đối yêu cầu hủy" submit={reason=>reply('DISPUTE',reason)}/></>}
        </>}
      </div>)}
      {d.offers.slice(1).map(o=><details key={o.id}><summary>Bản {o.version_no} · {states[o.state]}</summary><Summary offer={o} d={d}/></details>)}
    </fieldset>
  </section>
}

type Case=Request & {application_id:string;cause:string;opened_at:string}
export function OfferCases(){
  const [rows,show]=useState<Case[]>()
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  useEffect(()=>{
    let active:AbortController|undefined
    function load(){
      active?.abort();show(undefined)
      if(document.hidden)return
      const controller=new AbortController()
      active=controller
      void applications<Case[]>('/offer-cases',undefined,undefined,controller.signal)
        .then(r=>{if(!controller.signal.aborted){show(r);fail('')}})
        .catch(e=>{if(!controller.signal.aborted)fail(e.message)})
    }
    load()
    document.addEventListener('visibilitychange',load)
    return ()=>{active?.abort();document.removeEventListener('visibilitychange',load)}
  },[])
  return <section className="detail">
    <a href="/account/">← Tài khoản</a>
    <h1>Xác minh hủy sau nhận lời</h1>
    {error && <p role="alert">{error}</p>}
    {rows?.length===0 && <p>Chưa có yêu cầu cần xác minh.</p>}
    {rows?.map(r=><article className="panel apply" key={r.id}>
      <h2>{r.cause==='TIMEOUT'?'Quá hạn 72 giờ':'Hai bên chưa thống nhất'}</h2>
      <small>{time(r.opened_at)} · Mã đơn {r.application_id}</small>
      <p>{r.proposer==='CANDIDATE'?'Ứng viên':'Công ty'} đề nghị hủy · {r.reason}</p>
      {r.reply && <p>Phản hồi · {r.reply}</p>}
      {r.withdrawal_requested_at && <p>Đã đề nghị rút yêu cầu hủy</p>}
      <form onSubmit={e=>{
        e.preventDefault()
        const data=Object.fromEntries(new FormData(e.currentTarget))
        if(!confirm('Ghi kết luận đã xác minh?'))return
        wait(true)
        void applications('/offer-cases/'+r.id,{expectedRequestRev:r.rev,...data}).then(()=>location.reload())
          .catch(e=>{wait(false);fail(e.message)})
      }}>
        <label>Ý kiến ứng viên<textarea name="candidateView" required maxLength={1000}/></label>
        <label>Ý kiến công ty<textarea name="companyView" required maxLength={1000}/></label>
        <label>Căn cứ xác minh<textarea name="finding" required maxLength={2000}/></label>
        <label>Kết luận<select name="resolution" required defaultValue="">
          <option value="">Chọn kết luận</option><option value="KEEP">Giữ thỏa thuận</option>
          <option value="CANCEL">Hủy và kết thúc đơn</option>
          {r.withdrawal_requested_at && <option value="WITHDRAW">Xác nhận rút yêu cầu</option>}
        </select></label>
        <button disabled={busy}>Ghi kết luận</button>
      </form>
    </article>)}
  </section>
}
