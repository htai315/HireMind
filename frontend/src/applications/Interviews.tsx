import { useEffect, useState, type FormEvent } from 'react'
import { CalendarDays, ChevronLeft, ChevronRight, Clock3, Video, MapPin } from 'lucide-react'
import { applications } from './api'
import type { WorkflowData } from './Workflow'
import './interviews.css'

type Entry={id:string;topic:string;round_no:number;starts_at:string;zone:string;minutes:number;status:string;reminder?:number}
export type Slot=Entry & {active:boolean;version_no:number;jd_number:number;mode:string;place?:string;overlap:boolean
  candidate_ok:boolean;recruiter_ok:boolean;request_id?:string;proposed_at?:string;proposed_zone?:string;due_at?:string
  reason?:string;proposer?:string;private_note?:string;published_feedback?:string;criteria?:string;reply_by?:string}
type Appointment=Entry & {application_id:string;company:string;title:string}
type Criterion={name:string;question:string;note:string}
const labels:Record<string,string>={PENDING_CONFIRMATION:'Chờ xác nhận',CONFIRMED:'Đã xác nhận',RESCHEDULE_REQUESTED:'Chờ đổi giờ',
  RECONFIRM:'Chờ hai bên xác nhận lại',CANCELLED:'Đã hủy',DECLINED:'Đã từ chối lời mời',COMPLETED:'Đã gặp',
  NO_SHOW:'Vắng mặt',EXPIRED:'Hết hạn',SUPERSEDED:'Đã thay lịch'}
const zone=Intl.DateTimeFormat().resolvedOptions().timeZone
const when=(time:string,tz=zone)=>new Date(time).toLocaleString('vi-VN',{timeZone:tz,hour:'2-digit',minute:'2-digit',
  day:'2-digit',month:'2-digit',year:'numeric'})+' · '+tz
const local=(date:Date)=>new Date(date.getTime()-date.getTimezoneOffset()*60000).toISOString().slice(0,16)
const params=new URLSearchParams(location.search)
function Moment({slot:s}:{slot:Entry}){
  return <>
    <strong className="meeting-time"><Clock3 size={16}/>{when(s.starts_at,s.zone)} · {s.minutes} phút</strong>
    {s.zone!==zone && <small>Giờ của bạn · {when(s.starts_at)}</small>}
    {s.reminder && <p role="status">Sắp đến giờ phỏng vấn · Nhắc trước {s.reminder} giờ</p>}
  </>
}

function Reminders(){
  const [prefs,setPrefs]=useState<{day:boolean;hour:boolean}>()
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  useEffect(()=>{
    const c=new AbortController()
    void applications<{day:boolean;hour:boolean}>('/calendar/reminders',undefined,undefined,c.signal)
      .then(setPrefs).catch(e=>{if(!c.signal.aborted)fail(e.message)})
    return ()=>c.abort()
  },[])
  return <details className="panel apply"><summary>Nhắc lịch trên trang</summary>
    {error && <p role="alert">{error}</p>}
    {prefs && <form onSubmit={e=>{
      e.preventDefault()
      const f=new FormData(e.currentTarget)
      wait(true)
      void applications('/calendar/reminders',{day:f.has('day'),hour:f.has('hour')})
        .then(()=>location.reload()).catch(e=>{fail(e.message);wait(false)})
    }}>
      <p>Hiển thị lời nhắc khi bạn mở lịch hoặc xem đơn. Tạm dừng trong lúc chờ đổi giờ.</p>
      <label className="check"><input type="checkbox" name="day" defaultChecked={prefs.day}/>Trước 24 giờ</label>
      <label className="check"><input type="checkbox" name="hour" defaultChecked={prefs.hour}/>Trước 1 giờ</label>
      <button disabled={busy}>Lưu tùy chọn</button>
    </form>}
  </details>
}

export function Calendar(){
  const [month,setMonth]=useState(()=>new Date(new Date().getFullYear(),new Date().getMonth(),1))
  const [day,select]=useState<number>()
  const [rows,show]=useState<Appointment[]>()
  const [error,fail]=useState('')
  const y=month.getFullYear(),m=month.getMonth()
  useEffect(()=>{
    let active:AbortController|undefined
    function load(){
      active?.abort()
      const controller=new AbortController()
      active=controller
      show(undefined);fail('')
      if(document.hidden)return
      const range=new URLSearchParams({from:new Date(y,m,1).toISOString(),to:new Date(y,m+1,1).toISOString()})
      void applications<Appointment[]>('/calendar?'+range,undefined,undefined,controller.signal)
        .then(r=>{if(!controller.signal.aborted)show(r)})
        .catch(e=>{if(!controller.signal.aborted)fail(e.message)})
    }
    load()
    document.addEventListener('visibilitychange',load)
    return ()=>{active?.abort();document.removeEventListener('visibilitychange',load)}
  },[m,y])
  function move(n:number){select(undefined);setMonth(new Date(y,m+n,1))}
  const onDay=(n:number)=>rows?.filter(r=>new Date(r.starts_at).getDate()===n)
  const visible=day?onDay(day):rows
  return <section className="detail">
    <a href="/applications/">← Danh sách đơn</a>
    <h1>Lịch phỏng vấn</h1>
    <div className="panel">
      <div className="spread">
        <button aria-label="Tháng trước" onClick={()=>move(-1)}><ChevronLeft/></button>
        <h2>Tháng {m+1}/{y}</h2>
        <button aria-label="Tháng sau" onClick={()=>move(1)}><ChevronRight/></button>
      </div>
      <div className="interview-month">
        {['T2','T3','T4','T5','T6','T7','CN'].map(d=><small key={d}>{d}</small>)}
        {Array.from({length:new Date(y,m+1,0).getDate()},(_,i)=><button key={i} aria-pressed={day===i+1}
          aria-label={'Ngày '+(i+1)+', '+(onDay(i+1)?.length||0)+' lịch'}
          className={onDay(i+1)?.length?'booked':''}
          style={i===0?{gridColumnStart:1+(month.getDay()+6)%7}:undefined}
          onClick={()=>select(day===i+1?undefined:i+1)}>{i+1}</button>)}
      </div>
      <small>Ngày theo {zone} · Chọn ngày để lọc các buổi hẹn.</small>
    </div>
    <Reminders/>
    <div className="spread"><h2>{day?'Ngày '+day+'/'+(m+1):'Lịch trong tháng'}</h2>
      {day && <button onClick={()=>select(undefined)}>Cả tháng</button>}</div>
    {error?<p role="alert">{error}</p>:!visible?<p>Đang mở lịch…</p>:!visible.length?<p>Chưa có lịch hẹn.</p>:visible.map(r=>
      <a key={r.id} className="panel result" href={'?id='+r.application_id+'&slot='+r.id}>
        <div className="spread"><b>{r.company} · {r.title}</b>{labels[r.status]}</div>
        <h3>Vòng {r.round_no} · {r.topic}</h3><Moment slot={r}/>
      </a>)}
  </section>
}

type Send=(action:string,fields?:object)=>void

function ScheduleForm({invite,send}:{invite:boolean;send:Send}){
  const [online,choose]=useState(true)
  function submit(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    const fields=new FormData(e.currentTarget)
    const time=(key:string)=>new Date(String(fields.get(key))).toISOString()
    const start=time('start')
    send(invite?'INVITE':'REQUEST_CHANGE',{start,zone,due:fields.get('due')?time('due'):null,...invite?
      {topic:fields.get('topic'),minutes:Number(fields.get('minutes')),mode:online?'ONLINE':'ONSITE',place:fields.get('place')}:
      {reason:fields.get('reason')}})
  }
  return <details><summary>{invite?'Tạo vòng và mời phỏng vấn':'Đề nghị đổi giờ'}</summary>
    <form onSubmit={submit}>
      {invite && <label>Tên vòng<input name="topic" required maxLength={120} placeholder="Trao đổi kỹ thuật"/></label>}
      <div className="row">
        <label>{invite?'Giờ bắt đầu':'Giờ đề xuất'}<input type="datetime-local" name="start" required min={local(new Date())}/></label>
        {invite && <label>Thời lượng (phút)<input type="number" name="minutes" required defaultValue={45} min={1} max={1440}/></label>}
        <label>Hạn trả lời (tùy chọn)<input type="datetime-local" name="due" min={local(new Date())}/></label>
      </div>
      <small>Múi giờ · {zone}</small>
      {invite?<><label>Cách gặp<select onChange={e=>choose(e.target.value==='ONLINE')}>
          <option value="ONLINE">Trực tuyến</option><option value="ONSITE">Trực tiếp</option></select></label>
        <label>{online?'Liên kết phòng họp':'Địa chỉ gặp'}<input key={String(online)} name="place" type={online?'url':'text'} required maxLength={1000}/></label></>:
        <><label>Lý do đổi giờ<textarea name="reason" required maxLength={500}/></label>
        <p>Hai bên cần phản hồi trước giờ sớm hơn. Trong lúc chờ, lời nhắc lịch gốc sẽ tạm dừng.</p></>}
      <button className="primary">{invite?'Gửi lời mời':'Gửi đề nghị đổi giờ'}</button>
    </form>
  </details>
}

function Outcome({send}:{send:Send}){
  const [count,resize]=useState(0)
  return <details><summary>Ghi kết quả buổi gặp</summary>
    <form onSubmit={e=>{
      e.preventDefault()
      const f=new FormData(e.currentTarget)
      const criteria=Array.from({length:count},(_,i)=>({name:f.get('name'+i),question:f.get('question'+i),note:f.get('note'+i)}))
      send('COMPLETE',{reason:f.get('private'),criteria,feedback:f.has('publish')?f.get('feedback'):null})
    }}>
      <label>Nhận xét riêng<textarea name="private" maxLength={2000}/></label>
      {Array.from({length:count},(_,i)=><fieldset key={i}><legend>Đánh giá nội bộ {i+1}</legend>
        <label>Tiêu chí<input name={'name'+i} required maxLength={100}/></label>
        <label>Câu hỏi<input name={'question'+i} required maxLength={500}/></label>
        <label>Nhận xét<textarea name={'note'+i} required maxLength={1000}/></label></fieldset>)}
      <div className="row">{count<20 && <button type="button" onClick={()=>resize(count+1)}>Thêm tiêu chí</button>}
        {count>0 && <button type="button" onClick={()=>resize(count-1)}>Bỏ tiêu chí cuối</button>}</div>
      <label>Phản hồi cho ứng viên<textarea name="feedback" maxLength={1500}/></label>
      <label className="check"><input type="checkbox" name="publish"/>Công bố phần phản hồi cho ứng viên</label>
      <button className="primary">Hoàn thành vòng</button>
    </form>
    <form onSubmit={e=>{
      e.preventDefault()
      if(confirm('Xác nhận ứng viên vắng mặt?'))send('NO_SHOW',{reason:new FormData(e.currentTarget).get('reason')})
    }}><label>Căn cứ ghi nhận vắng<textarea name="reason" maxLength={2000} required/></label>
      <button>Ghi nhận vắng</button></form>
  </details>
}

function Controls({slot:s,role,send}:{slot:Slot;role:string;send:Send}){
  const candidate=role==='CANDIDATE'
  const [now,tick]=useState(Date.now)
  useEffect(()=>{const t=setInterval(()=>tick(Date.now()),10000);return ()=>clearInterval(t)},[])
  const start=Date.parse(s.starts_at)
  if(now>=start)return s.status!=='CONFIRMED'?<p>Lịch đã hết hạn. Tải lại để cập nhật trạng thái.</p>:
    now>=start+60000*s.minutes?!candidate?<Outcome send={send}/>:<p>Đang chờ kết quả.</p>:<p>Đang trong giờ hẹn.</p>
  const pending=s.status==='PENDING_CONFIRMATION'
  if(pending && s.reply_by && Date.parse(s.reply_by)<=now)return <p>Đã hết hạn trả lời. Hãy tải lại để cập nhật.</p>
  const canConfirm=(pending||s.status==='RECONFIRM') && !(candidate?s.candidate_ok:s.recruiter_ok)
  return <>
    {pending && s.reply_by && <p>Xác nhận trước {when(s.reply_by)}</p>}
    {s.status==='RECONFIRM' && <p>Cả hai bên phải xác nhận lại giờ gốc. {canConfirm?'':'Đang chờ bên còn lại.'}</p>}
    {s.proposed_at && <div className="proposal">
      <strong>Giờ đề xuất · {when(s.proposed_at,s.proposed_zone)}</strong>
      <p>{s.reason}</p>
      <p>Phản hồi trước {when(s.due_at!)}. Đã tạm dừng nhắc giờ gốc.</p>
      {Date.parse(s.due_at!)<=now?<p>Đã hết hạn phản hồi.</p>:s.proposer===role?<p>Chờ bên còn lại trả lời.</p>:
        <div className="row"><button className="primary" onClick={()=>send('ACCEPT_CHANGE')}>Đồng ý giờ mới</button>
          <button onClick={()=>send('DECLINE_CHANGE')}>Từ chối đổi giờ</button></div>}
    </div>}
    <div className="row">
      {canConfirm && <button className="primary" onClick={()=>send('CONFIRM')}>{pending?'Xác nhận lịch':'Xác nhận lại giờ gốc'}</button>}
      {pending && candidate && <button onClick={()=>{if(confirm('Từ chối buổi phỏng vấn này? Đơn vẫn được xử lý.'))send('DECLINE')}}>Từ chối lời mời</button>}
      {!candidate && <button className="danger" onClick={()=>{if(confirm('Hủy cả buổi và mọi đề nghị đổi giờ?'))send('CANCEL')}}>Hủy buổi phỏng vấn</button>}
    </div>
    {s.status==='CONFIRMED' && <ScheduleForm invite={false} send={send}/>}
  </>
}

export function Interviews({d}:{d:WorkflowData & {interviews:Slot[]}}){
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  const current=d.interviews.find(s=>s.active)
  const stale=params.has('slot') && current?.id!==params.get('slot')
  const invite=d.role==='RECRUITER' && ['SHORTLISTED','INTERVIEWED'].includes(d.state)
  if(!invite && !d.interviews.length)return null
  const send:Send=(action,fields={})=>{
    if(busy)return
    wait(true);fail('')
    void applications('/'+d.id+'/interviews',{action,expectedRev:d.rev,slot:current?.id,request:current?.request_id,...fields})
      .then(()=>location.replace('/applications/?id='+d.id))
      .catch(e=>{fail((e as Error).message);wait(false)})
  }
  return <article className="panel apply meeting">
    <div className="spread"><h2>Phỏng vấn</h2><a href="?calendar=1"><CalendarDays size={17}/>Lịch tháng</a></div>
    {error && <p role="alert">{error} <a href={'?id='+d.id}>Tải lại đơn</a></p>}
    {stale && <p role="alert">Liên kết thuộc phiên bản cũ. <a href={'?id='+d.id}>Mở đơn mới nhất</a></p>}
    <fieldset disabled={busy}>
      {!stale && invite && <ScheduleForm invite send={send}/>}
      {d.interviews.map(s=><section className="meeting-slot" key={s.id}>
        <div className="spread"><b>Vòng {s.round_no} · {s.topic}</b><span>{labels[s.status]}</span></div>
        <Moment slot={s}/>
        <p><small>Lịch v{s.version_no} · JD v{s.jd_number}</small></p>
        {s.place && (s.mode==='ONLINE'?<a href={s.place} target="_blank" rel="noopener noreferrer"><Video size={17}/>Mở phòng họp</a>:
          <p><MapPin size={16}/> {s.place}</p>)}
        {s.active && s.overlap && <p role="alert">Giờ {s.proposed_at?'đề xuất':'hẹn'} trùng với lịch khác của bạn.</p>}
        {s.active && !stale && d.can_grant && <Controls slot={s} role={d.role} send={send}/>}
        {s.published_feedback && <p>Phản hồi đã công bố · {s.published_feedback}</p>}
        {s.private_note && <p>Ghi chú riêng · {s.private_note}</p>}
        {s.criteria && (JSON.parse(s.criteria) as Criterion[]).map((c,i)=><p key={i}><b>{c.name}</b> · {c.question} · {c.note}</p>)}
      </section>)}
    </fieldset>
  </article>
}
