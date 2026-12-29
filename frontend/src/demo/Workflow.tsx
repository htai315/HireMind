import type { Dispatch } from 'react'
import { CalendarDays, Check, CircleCheck, LockKeyhole, ShieldCheck } from 'lucide-react'
import { canWithdraw, ended, fixture, jobVersion, snapshot, type Action, type Stage, type State } from './model'
import { Document } from './Compare'

export type Props = { s:State; send:Dispatch<Action> }
const { job, examples } = fixture
const labels:Record<Stage,string> = {
  NONE:'Chưa nộp', APPLIED:'Đã nộp', REVIEWING:'Đang xem xét', SHORTLISTED:'Đã vào danh sách chọn',
  INTERVIEW_SCHEDULED:'Đã lên lịch phỏng vấn', INTERVIEWED:'Đã phỏng vấn', OFFERED:'Đã gửi đề nghị',
  OFFER_ACCEPTED:'Đã nhận lời', HIRED:'Đã tuyển', OFFER_DECLINED:'Đã từ chối đề nghị', WITHDRAWN:'Đã rút',
}

function actionLabel(s:State) {
  switch (s.stage) {
    case 'APPLIED': return 'Bắt đầu xem xét'
    case 'REVIEWING': return 'Đưa vào danh sách chọn'
    case 'SHORTLISTED': return 'Mời phỏng vấn'
    case 'INTERVIEW_SCHEDULED':
      if (s.schedule==='CHANGE_REQUESTED') return 'Đồng ý giờ mới'
      return s.schedule==='CONFIRMED' ? 'Hoàn tất phỏng vấn' : ''
    case 'INTERVIEWED': return 'Gửi đề nghị'
    case 'OFFER_ACCEPTED': return 'Xác nhận đã tuyển'
    default: return ''
  }
}

export function Application({s,send}: Props) {
  const record = snapshot(s)
  if (!record) return null
  const owner = s.role==='an'
  const next = actionLabel(s)
  return <section className="card padded flow" aria-live="polite">
    <div className="inline between">
      <h2><CircleCheck/><strong>{record.id}</strong> · {labels[s.stage]}</h2>
      <span className="badge">CV v{record.cv} · JD v{record.jd}</span>
    </div>
    <p>Liên hệ đã nộp · {record.contact} {jobVersion(s)!==record.jd && ' · Tin đã đổi, bản nộp vẫn được giữ.'}</p>
    <ol>{s.history.map(item=><li key={item}>{labels[item]}</li>)}</ol>
    {s.schedule!=='NONE' && <div className="inline">
      <CalendarDays/>{s.secondSlot ? examples.alternative : examples.slot} (GMT+7)
      {s.schedule==='CHANGE_REQUESTED' ? ' · Đề xuất ' + examples.alternative
        : s.schedule==='CONFIRMED' ? ' · Đã xác nhận' : s.schedule==='COMPLETED' ? ' · Đã hoàn tất' : ' · Chờ An xác nhận'}
    </div>}
    {(s.stage==='OFFERED' || s.stage==='OFFER_ACCEPTED' || (!owner && s.stage==='INTERVIEWED')) &&
      <p>Đề nghị · {examples.offer}</p>}
    {!owner && <>
      <p>Phân tích cho công ty A · {s.recruiterAI ? (s.ai ? 'Được phép trên đơn này' : 'AI đang tắt') : 'Chưa có quyền'}</p>
      <label>Ghi chú nội bộ của Lan
        <textarea value={s.note} placeholder={examples.note} maxLength={300}
          onChange={e=>send({type:'note',text:e.target.value})}/>
      </label>
    </>}
    {owner ? <div className="inline">
      {s.schedule==='PENDING_CONFIRMATION' && <>
        <button className="primary" onClick={()=>send({type:'confirm'})}>Xác nhận lịch</button>
        <button onClick={()=>send({type:'reschedule'})}>Đề xuất {examples.alternative}</button>
      </>}
      {s.stage==='OFFERED' && <>
        <button className="primary" onClick={()=>send({type:'accept'})}>Nhận lời</button>
        <button onClick={()=>send({type:'decline'})}>Từ chối đề nghị</button>
      </>}
      {s.recruiterAI && <button onClick={()=>send({type:'revokeRecruiter'})}>Thu quyền phân tích của công ty</button>}
      {canWithdraw(s) && <button onClick={()=>send({type:'withdraw'})}>Rút đơn</button>}
    </div> : next && <button className="primary" onClick={()=>send({type:'advance'})}>{next}</button>}
  </section>
}

export function Notice({title, message}:{title:string; message:string}) {
  return <section className="card notice">
    <LockKeyhole/><h1>{title}</h1><p>{message}</p>
  </section>
}

export function Recruiter({s,send}:Props) {
  const record = snapshot(s)
  if (!record) {
    if (s.restricted) return <Notice title="Tin đã bị hạn chế" message="Quyền truy cập hồ sơ của tin này đã bị khóa."/>
    if (ended(s)) return <Notice title={labels[s.stage]} message="Đơn đã kết thúc. Quyền xem hồ sơ đã đóng."/>
    return <Notice title="Chưa có đơn ứng tuyển" message="Chuyển sang vai An để nộp hồ sơ vào công ty A."/>
  }
  return <>
    <h1>{job.title}</h1>
    <div className="columns">
      <Application s={s} send={send}/>
      <Document version={record.cv}/>
    </div>
  </>
}

const checks = ['Xác minh công ty A','Trả JD v1 để sửa','Duyệt JD v2','Duyệt JD v3','Duyệt JD v4']
const reasons = ['Kiểm tra quyền đại diện của Lan và thông tin pháp nhân.',
  ...job.versions.map(v=>v.summary), examples.optionalRevision.summary]

export function Admin({s, send}: Props) {
  const version = jobVersion(s)
  return <section className="card padded flow">
    <h1>Kiểm duyệt công ty A</h1>
    <h2><ShieldCheck/>{s.restricted ? 'Tin bị hạn chế' : version ? 'Đang công khai JD v'+version : 'Tin chưa công khai'}</h2>
    {checks.map((title,index)=><div key={title} className="review">
      <span className="code">{s.review>index ? <Check/> : index+1}</span>
      <div><h3>{title}</h3><p>{reasons[index]}</p></div>
      {s.review===index && !s.restricted && <button className="primary"
        onClick={()=>send({type:index===4 ? 'publish4' : 'approve'})}>{title}</button>}
    </div>)}
    <div className="inline">
      {version>0 && !s.restricted && <button onClick={()=>send({type:'restrict'})}>Hạn chế tin</button>}
      <button onClick={()=>send({type:'startReview'})}>Làm lại từ bước xác minh</button>
    </div>
    <p>Làm lại sẽ xóa các thao tác trong bản mẫu. JD v4 dành cho nhánh nộp lại.</p>
  </section>
}
