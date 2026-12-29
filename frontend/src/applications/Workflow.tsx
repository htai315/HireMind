import { useState } from 'react'
import { Description, Options } from '../jobs/JobContent'
import { date, type Draft } from '../jobs/model'
import { applications, root } from './api'

type Terms=Draft & {version_no:number}
type DocumentRequest={id:string;document_type:string;purpose:string;due_at:string;state:string;original_name?:string;response_link?:string}
export type WorkflowData={
  id:string;job_id:string;rev:number;state:string;role:string;can_grant:boolean;accepting:boolean
  previous_id?:string;next_id?:string;jd:Terms;effective?:Terms;proposal?:Terms & {target:string}
  effective_version_id:string;documents:DocumentRequest[];notes?:{body:string;created_at:string}[]
}
const reasons={
  SKILL_MISMATCH:'Kỹ năng chưa phù hợp', EXPERIENCE_MISMATCH:'Kinh nghiệm chưa phù hợp',
  SALARY_MISMATCH:'Mức lương',LOCATION_MISMATCH:'Địa điểm làm việc',INTERVIEW_RESULT:'Kết quả phỏng vấn',
  POSITION_FILLED:'Đã tuyển đủ',POSITION_CANCELLED:'Vị trí đã hủy',OTHER:'Khác'
}
const documentStatus:Record<string,string>={PENDING:'Đang chờ',EXPIRED:'Quá hạn',SUBMITTED:'Đã gửi',DECLINED:'Đã từ chối',CANCELLED:'Đã hủy'}

export function Workflow({d}:{d:WorkflowData}){
  const candidate=d.role==='CANDIDATE'
  const active=['APPLIED','REVIEWING','SHORTLISTED','INTERVIEW_SCHEDULED','INTERVIEWED','OFFER_REVIEW'].includes(d.state)
  const offerLocked=['OFFERED','OFFER_ACCEPTED'].includes(d.state)
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  const [open,show]=useState('')
  const [key]=useState(()=>crypto.randomUUID())
  const [reply,setReply]=useState('')
  const url='/'+d.id
  const job='/jobs/?id='+d.job_id
  const proposed=d.proposal
  async function run(work:()=>Promise<unknown>,closed=false){
    if(busy)return
    wait(true);fail('')
    try {
      await work()
      if(closed)location.replace('/applications/?closed=1&job='+d.job_id)
      else location.reload()
    } catch(e){fail((e as Error).message);wait(false)}
  }
  function act(action:string,fields:object={}){
    void run(()=>applications(url+'/actions',{expectedRev:d.rev,action,...fields}),action==='REJECT')
  }
  function upload(id:string,data:FormData){
    data.set('expectedRev',String(d.rev))
    void run(async()=>{
      const r=await fetch(root+url+'/documents/'+id,{method:'POST',headers:{'X-HM-Request':'1'},body:data})
      if(!r.ok)throw new Error((await r.json().catch(()=>null))?.message||'Không gửi được tệp. Hãy kiểm tra định dạng và dung lượng.')
    })
  }
  return <>
    {candidate && <div className="panel">
      <div className="row">
        {active && <button disabled={busy} onClick={()=>{
          if(confirm('Rút đơn và kết thúc quyền xem hồ sơ của công ty? Bạn có thể nộp lại nếu tin còn nhận hồ sơ.'))
            void run(()=>applications(url+'/withdraw',{expectedRev:d.rev},key))
        }}>Rút đơn</button>}
        {d.accepting && d.state==='APPLIED' && <a className="primary" href={job+'&replace='+d.id}>Thay CV</a>}
        {d.accepting && d.state==='WITHDRAWN' && !d.next_id && <a className="primary" href={job}>Nộp lại</a>}
        {d.previous_id && <a href={'?id='+d.previous_id}>Lần nộp trước</a>}
        {d.next_id && <a href={'?id='+d.next_id}>Lần nộp tiếp theo</a>}
      </div>
      {active && !d.can_grant && <p>Đơn đang tạm ngừng xử lý. Bạn vẫn có thể rút đơn.</p>}
      {!active && !offerLocked && <small>Công ty không còn quyền mở hồ sơ của lần nộp này.</small>}
    </div>}
    {d.effective && !proposed && <details className="panel"><summary>Điều kiện đã đồng ý · JD v{d.effective.version_no}</summary>
      <Description d={d.effective}/></details>}
    {proposed && <section className="panel">
      <h2>Điều kiện tuyển dụng đã thay đổi</h2>
      <p>Đơn vẫn áp dụng điều kiện đã xác nhận cho tới khi ứng viên đồng ý bản mới. Khi đó quyền AI cũ sẽ hết hiệu lực.</p>
      <div className="comparison">
        <div><h3>Đang áp dụng · v{(d.effective||d.jd).version_no}</h3><Description d={d.effective||d.jd}/></div>
        <div><h3>Đề xuất · v{proposed.version_no}</h3><Description d={proposed}/></div>
      </div>
      {candidate && active && d.can_grant && <div className="row">
        <button disabled={busy} onClick={()=>act('DECLINE_JD',{target:proposed.target})}>Giữ điều kiện cũ</button>
        <button className="primary" disabled={busy} onClick={()=>{
          if(confirm('Áp dụng điều kiện mới và thu hồi quyền AI của bản trước?'))act('ACCEPT_JD',{target:proposed.target})
        }}>Đồng ý điều kiện mới</button>
      </div>}
    </section>}
    {d.documents.map(doc=><section key={doc.id} className="panel apply">
      <div className="spread"><h3>{doc.document_type}</h3><strong>{documentStatus[doc.state]}</strong></div>
      <p>{doc.purpose}</p><small>Hạn bổ sung {date(doc.due_at)}</small>
      {doc.state==='PENDING' && active && d.can_grant && <>
        {candidate && <form onSubmit={e=>{e.preventDefault();upload(doc.id,new FormData(e.currentTarget))}}>
          <label>Tài liệu PDF hoặc DOCX đến 10 MB<input name="file" type="file" required accept=".pdf,.docx"/></label>
          <button disabled={busy} className="primary">Gửi tài liệu</button>
        </form>}
        {candidate && <form onSubmit={e=>{
          e.preventDefault()
          const link=new FormData(e.currentTarget).get('url')
          void run(()=>applications(url+'/documents/'+doc.id+'/link',{expectedRev:d.rev,url:link}))
        }}>
          <label>Hoặc gửi liên kết HTTPS<input name="url" type="url" required maxLength={2048} placeholder="https://…"/></label>
          <small>Công ty có thể lưu liên kết ngoài. Bạn quản lý quyền mở tại trang đích.</small>
          <button disabled={busy}>Gửi liên kết</button>
        </form>}
        <button disabled={busy} onClick={()=>{
          if(confirm('Kết thúc yêu cầu bổ sung này?'))act(candidate?'DECLINE_DOCUMENT':'CANCEL_DOCUMENT',{target:doc.id})
        }}>{candidate?'Từ chối bổ sung':'Hủy yêu cầu'}</button>
      </>}
      {doc.response_link && d.can_grant && <p>Liên kết ngoài · <a href={doc.response_link} target="_blank" rel="noopener noreferrer">{doc.response_link}</a></p>}
      {doc.original_name && d.can_grant && <>
        <p><button onClick={()=>show(open===doc.id?'':doc.id)}>{open===doc.id?'Ẩn tài liệu':'Xem '+doc.original_name}</button></p>
        {open===doc.id && <iframe src={root+url+'/documents/'+doc.id} title="Tài liệu bổ sung"/>}
      </>}
    </section>)}
    {!candidate && active && <section className="panel apply">
      <h2>Xử lý hồ sơ</h2>
      <div className="row">
        {d.state==='APPLIED' && <button disabled={busy} className="primary" onClick={()=>act('REVIEW')}>Bắt đầu xem xét</button>}
        {d.state==='REVIEWING' && <button disabled={busy} className="primary" onClick={()=>act('SHORTLIST')}>Chọn qua hồ sơ</button>}
      </div>
      <form onSubmit={e=>{e.preventDefault();act('NOTE',{note:new FormData(e.currentTarget).get('note')})}}>
        <label>Ghi chú nội bộ<textarea name="note" required maxLength={2000} rows={2}/></label>
        <button disabled={busy}>Lưu ghi chú</button>
      </form>
      {d.notes?.map((n,i)=><p key={i}><small>{date(n.created_at)}</small> · {n.body}</p>)}
      <details><summary>Yêu cầu bổ sung tài liệu</summary>
        <form onSubmit={e=>{
          e.preventDefault()
          const data=new FormData(e.currentTarget)
          act('REQUEST',{documentType:data.get('type'),purpose:data.get('purpose'),dueAt:new Date(String(data.get('due'))).toISOString()})
        }}>
          <label>Loại tài liệu<input name="type" required maxLength={100}/></label>
          <label>Mục đích<input name="purpose" required maxLength={500}/></label>
          <label>Hạn bổ sung<input type="datetime-local" name="due" required/></label>
          <button disabled={busy}>Gửi yêu cầu</button>
        </form>
      </details>
      {d.state!=='APPLIED' && <details><summary>Từ chối hồ sơ</summary>
        <form onSubmit={e=>{
          e.preventDefault()
          const data=new FormData(e.currentTarget)
          if(confirm('Kết thúc đơn và gửi lời nhắn đã xem trước?'))act('REJECT',{reason:data.get('reason'),note:data.get('note'),message:reply,confirmed:true})
        }}>
          <label>Lý do nội bộ<select name="reason" required><option value="">Chọn lý do</option><Options values={reasons}/></select></label>
          <label>Diễn giải riêng<textarea name="note" maxLength={2000}/></label>
          <label>Lời nhắn ứng viên<textarea value={reply} maxLength={1500} onChange={e=>setReply(e.target.value)}/></label>
          <h3>Ứng viên sẽ thấy</h3><p style={{whiteSpace:'pre-wrap'}}>{reply.trim()||'Hồ sơ chưa được chọn cho vị trí này.'}</p>
          <button disabled={busy}>Xác nhận từ chối</button>
        </form>
      </details>}
    </section>}
    {error && <p role="alert">{error} <a href={location.href}>Tải lại đơn</a></p>}
  </>
}
