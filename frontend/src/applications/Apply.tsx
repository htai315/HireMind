import { useEffect, useState } from 'react'
import { ArrowRight, Check, Upload } from 'lucide-react'
import { request } from '../candidate/api'
import type { Version } from '../candidate/Library'
import { api, type Job } from '../jobs/model'
import { Description } from '../jobs/JobContent'
import { applications, consentText, policy } from './api'

type Contact = {email:string;phone:string|null}
async function activeCandidate(){
  const res=await fetch('/api/v1/auth/me')
  if(!res.ok)throw new Error('Hãy đăng nhập bằng tài khoản ứng viên.')
  const user:{activeRole:string;id:string}=await res.json()
  if(user.activeRole!=='CANDIDATE') throw new Error('Hãy chuyển sang vai trò ứng viên.')
  return user.id
}
type Preview = {key:string;job:Job;cv:Version;email:string;phone?:string;letter?:string;allow:boolean}

export function Apply({job}:{job:Job}) {
  const replaceId=new URLSearchParams(location.search).get('replace')
  const [original,setOriginal]=useState<{rev:number;resume_version_id:string}>()
  const [reapply,setReapply]=useState(false)
  const [opened,open]=useState(false)
  const [versions,setVersions]=useState<Version[]>([])
  const [choice,select]=useState('')
  const [email,setEmail]=useState('')
  const [phone,setPhone]=useState('')
  const [letter,setLetter]=useState('')
  const [allow,setAllow]=useState(false)
  const [preview,show]=useState<Preview>()
  const [busy,wait]=useState(false)
  const [error,fail]=useState('')
  const [confirmed,confirm]=useState(false)
  const [changed,replace]=useState<Job>()
  const [prior,receipt]=useState('')
  const [uploading,upload]=useState(false)
  const [actor,setActor]=useState('')
  const [hidden,hide]=useState(false)
  const [showFile,toggleFile]=useState(false)
  const cv=versions.find(v=>v.version===choice)
  const latest=changed??job
  const stale=preview && preview.job.version_id!==latest.version_id

  useEffect(()=>{
    if(!actor)return
    let generation=0
    function recheck(){
      const current=++generation
      hide(true)
      if(document.hidden)return
      void activeCandidate().catch(()=>'').then(user=>{
        if(current!==generation)return
        if(user!==actor){
          open(false);show(undefined);confirm(false);receipt('');setActor('');setVersions([])
          setEmail('');setPhone('');setLetter('');setAllow(false);select('');toggleFile(false)
          fail('Phiên đã thay đổi. Hãy mở lại biểu mẫu.')
        }
        hide(false)
      })
    }
    document.addEventListener('visibilitychange',recheck)
    window.addEventListener('pageshow',recheck)
    return ()=>{
      generation++
      document.removeEventListener('visibilitychange',recheck)
      window.removeEventListener('pageshow',recheck)
    }
  },[actor])

  async function run(work:()=>Promise<void>) {
    wait(true);fail('')
    try {await work()}
    catch(e){fail((e as Error).message)}
    finally {wait(false)}
  }
  function start(){
    void run(async()=>{
      const user=await activeCandidate()
      const [{profile},files,existing]=await Promise.all([request<{profile:Contact}>(''),request<Version[]>('/resumes'),
        applications<{items:{id:string;state:string;rev:number}[]}>('?job='+job.id)])
      const last=existing.items[0]
      const previous=replaceId && last?.id===replaceId && last.state==='APPLIED'
        ?await applications<{rev:number;resume_version_id:string}>('/'+last.id):undefined
      if(user!==await activeCandidate()) throw new Error('Phiên đã thay đổi. Hãy thử lại.')
      setActor(user)
      if(replaceId && !previous)throw new Error('Đơn đã thay đổi. Mở lại đơn để kiểm tra.')
      if(last && last.state!=='WITHDRAWN' && !previous){receipt(last.id);return}
      setOriginal(previous);setReapply(last?.state==='WITHDRAWN')
      setEmail(profile.email);setPhone(profile.phone||'')
      const choices=files.filter(v=>v.version!==previous?.resume_version_id)
      setVersions(choices)
      select(choices.find(v=>v.ready && v.selected)?.version||'')
      upload(!choices.some(v=>v.ready))
      open(true)
    })
  }
  function submit(){
    if(!preview || !confirmed || stale || busy)return
    void run(async()=>{
      try {
        const result=await applications<{applicationId:string}>(original?'/'+replaceId+'/replace-resume':'',{
          expectedRev:original?.rev,
          jobId:preview.job.id,jobVersionId:preview.job.version_id,resumeVersionId:preview.cv.version,
          email:preview.email,phone:preview.phone,coverLetter:preview.letter,confirmed:true,
          recruiterAnalysisAllowed:preview.allow,policyVersion:policy
        },preview.key)
        location.replace('/applications/?id='+result.applicationId)
      } catch(e) {
        const current=await api<Job>('/'+job.id).catch(()=>undefined)
        if(current && current.version_id!==preview.job.version_id){replace(current);confirm(false)}
        throw e
      }
    })
  }
  if(hidden)return <p>Đang kiểm tra phiên…</p>
  if(prior)return <a className="primary" href={'/applications/?id='+prior}>Xem đơn đã gửi<ArrowRight/></a>
  return <article className="panel apply">
    {!opened?<div className="spread">
      <b>JD v{job.version_no} · {job.title}</b>
      <button disabled={busy} className="primary" onClick={start}>{replaceId?'Chọn CV thay thế':'Ứng tuyển'}<ArrowRight/></button>
    </div>:preview?<section>
      <h2>Kiểm tra trước khi nộp</h2>
      {original && <p>Đơn cũ sẽ được rút khi đơn mới được tạo thành công. Quyền đọc CV cũ và các yêu cầu bổ sung đang chờ sẽ kết thúc.</p>}
      {reapply && <p>Bạn đang nộp lại. Đơn đã rút sẽ được giữ trong lịch sử.</p>}
      {stale && <div role="alert">JD đã thay đổi. Đối chiếu hai bản và quay lại bước chọn hồ sơ để xác nhận bản mới.</div>}
      <p>{preview.job.company} · {preview.job.title} · JD v{preview.job.version_no}</p>
      {stale && <><Description d={preview.job} end={preview.job.closes_at}/>
        <h3>Bản mới · JD v{latest.version_no}</h3><Description d={latest} end={latest.closes_at}/></>}
      <h3>{preview.cv.original_name} · CV v{preview.cv.version_no}</h3>
      <button onClick={()=>toggleFile(!showFile)}>{showFile?'Ẩn tệp':'Xem tệp sắp gửi'}</button>
      {showFile && <iframe title="CV sắp gửi" src={'/api/v1/candidate/resumes/'+preview.cv.version+'/file?preview=true'}/>}
      <p>{preview.email}{preview.phone && ' · '+preview.phone}</p>
      {preview.letter && <><h3>Thư giới thiệu</h3><p>{preview.letter}</p></>}
      <p>{preview.allow?consentText:'Không cho phép công ty phân tích bằng AI.'}</p>
      <p>Người phụ trách có thể đọc toàn bộ tệp, liên hệ và thư trên. Các CV khác, lịch sử và nhận xét AI cá nhân vẫn riêng tư.</p>
      <label className="check"><input type="checkbox" disabled={busy||!!stale} checked={confirmed}
        onChange={e=>confirm(e.target.checked)}/>Tôi xác nhận gửi hồ sơ này cho {preview.job.company} theo JD v{preview.job.version_no}.</label>
      <div className="row"><button disabled={busy} onClick={()=>{show(undefined);confirm(false);fail('')}}>Quay lại chỉnh sửa</button>
        <button className="primary" disabled={!confirmed||!!stale||busy} onClick={submit}><Check/>{busy?'Đang gửi…':original?'Xác nhận thay CV':reapply?'Xác nhận nộp lại':'Xác nhận nộp'}</button></div>
    </section>:<>
      <div className="spread"><h2>Hồ sơ ứng tuyển · JD v{latest.version_no}</h2><a href="/candidate/">Thư viện CV</a></div>
      {changed && changed.version_id!==job.version_id && <Description d={latest} end={latest.closes_at}/>}
      <label>Phiên bản CV<select value={choice} disabled={busy} onChange={e=>{select(e.target.value);upload(false)}}>
        <option value="">Chọn CV trong thư viện</option>
        {versions.filter(v=>v.ready).map(v=><option key={v.version} value={v.version}>
          {v.name} · v{v.version_no} · {v.original_name}{v.selected?' · Mặc định':''}</option>)}
      </select></label>
      <button disabled={busy} onClick={()=>upload(!uploading)}><Upload/>{uploading?'Ẩn tải lên':'Tải CV mới'}</button>
      {uploading && <form onSubmit={e=>{
        e.preventDefault()
        const data=new FormData(e.currentTarget)
        void run(async()=>{
          const added=await request<{version:string}>('/resumes',data)
          setVersions((await request<Version[]>('/resumes')).filter(v=>v.version!==original?.resume_version_id));select(added.version);upload(false)
        })
      }}>
        <p>Tệp được lưu riêng trong thư viện. Chưa gửi cho công ty và chưa cấp quyền đọc bằng AI.</p>
        <label>Tên CV<input name="name" maxLength={120} required/></label>
        <label>Tệp PDF hoặc DOCX đến 10 MB<input type="file" name="file" accept=".pdf,.docx" required/></label>
        <button disabled={busy}>Lưu và chọn CV</button>
      </form>}
      <form onSubmit={e=>{
        e.preventDefault()
        if(cv && !busy) {fail('');confirm(false);show({key:crypto.randomUUID(),job:latest,cv,email:email.trim(),
          phone:phone.trim()||undefined,letter:letter.trim()||undefined,allow})}
      }}>
        <div className="pair"><label>Email liên hệ<input type="email" required value={email} maxLength={254} onChange={e=>setEmail(e.target.value)}/></label>
          <label>Điện thoại (tùy chọn)<input type="tel" value={phone} maxLength={40} onChange={e=>setPhone(e.target.value)}/></label></div>
        <label>Thư giới thiệu (tùy chọn)<textarea rows={4} value={letter} maxLength={3000} onChange={e=>setLetter(e.target.value)}/></label>
        <label className="check"><input type="checkbox" checked={allow} onChange={e=>setAllow(e.target.checked)}/>{consentText}</label>
        <small>Không bắt buộc. Công ty chỉ đối chiếu bản nộp này với JD đã xác nhận. Bạn có thể thu hồi trong đơn.</small>
        <button className="primary" disabled={!cv||busy||uploading}>Xem trước hồ sơ<ArrowRight/></button>
      </form>
    </>}
    {error && <div role="alert">{error} <a href="/account/">Tài khoản</a> · <a href="/applications/">Đơn đã gửi</a></div>}
  </article>
}
