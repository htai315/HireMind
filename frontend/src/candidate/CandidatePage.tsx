import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { ArrowLeft, ArrowRight, BriefcaseBusiness, Check, FileText, GraduationCap, LockKeyhole, Plus, Star, UserRound, X } from 'lucide-react'
import { Library, type Version } from './Library'
import { base, request, type Run } from './api'
import './candidate.css'

type Personal = {id:string|null; display_name:string; avatar_id?:string; email:string; phone:string; bio:string; readiness:string; available:string
  notice_days:number; relocation:boolean; onsite:boolean; timezone:string; rev:number}
type Item = {id:string; rev:number; kind:string; name:string; detail:string; option:string; start:string; ending:string; ongoing:boolean}
type Skill = {id:string; rev:number; name:string; learning:boolean}
type Profile = {profile:Personal; entries:Item[]; skills:Skill[]}
const types:Record<string,string>={EDUCATION:'Học vấn',WORK:'Kinh nghiệm',PROJECT:'Dự án',CERTIFICATE:'Chứng chỉ',
  LANGUAGE:'Ngoại ngữ',LINK:'Liên kết',GOAL:'Vị trí mong muốn',LOCATION:'Địa điểm',SALARY:'Thu nhập',
  MODE:'Hình thức làm việc',SKILL:'Công nghệ muốn dùng',TIMEZONE:'Múi giờ',FREQUENCY:'Tần suất đến văn phòng'}
const work:Record<string,string>={FULL_TIME:'Toàn thời gian',PART_TIME:'Bán thời gian',INTERN:'Thực tập',FREELANCE:'Tự do'}
const goals:Record<string,string>={CURRENT:'Theo hiện tại',TARGET:'Theo mục tiêu',MIXED:'Kết hợp'}
const degrees:Record<string,string>={PREFERRED:'Ưu tiên',REQUIRED:'Bắt buộc'}
const background=['EDUCATION','WORK','PROJECT','CERTIFICATE','LANGUAGE','LINK']
const needs=Object.keys(types).filter(k=>!background.includes(k))
const options=(items:Record<string,string>)=>Object.entries(items).map(([id,name])=><option key={id} value={id}>{name}</option>)
const sections=[
  {title:'Thư viện CV',icon:FileText},{title:'Thông tin cá nhân',icon:UserRound},
  {title:'Học vấn và kinh nghiệm',icon:GraduationCap},{title:'Kỹ năng',icon:Star},{title:'Nhu cầu tìm việc',icon:BriefcaseBusiness},
]
function PersonalForm({p,run}:{p:Personal;run:Run}) {
  function photo(file?:File) {
    const form=new FormData()
    form.set('rev',String(p.rev))
    if (file) form.set('file',file)
    else form.set('remove','true')
    void run(()=>request('/avatar',form),file?'Đã cập nhật ảnh đại diện.':'Đã gỡ ảnh đại diện.')
  }
  function save(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form=new FormData(e.currentTarget)
    void run(()=>request('/profile',{...Object.fromEntries(form),rev:p.rev,available:form.get('available')||null,
      notice:form.get('notice')?Number(form.get('notice')):null,relocation:form.has('relocation'),onsite:form.has('onsite')}),'Đã lưu hồ sơ.')
  }
  return <form className="sheet" onSubmit={save}>
    <div>
      <label>Ảnh đại diện<input type="file" accept="image/png,image/jpeg" onChange={e=>{
        const file=e.target.files?.[0]
        if (file) photo(file)
      }}/></label>
      <div className="spread"><p>JPEG hoặc PNG tối đa 2 MB. Ảnh được cắt vuông ở giữa.</p>
        {p.avatar_id && <button type="button" className="danger" onClick={()=>photo()}>Gỡ ảnh</button>}</div>
    </div>
    <div className="pair">
      <label>Email liên hệ<input required type="email" name="email" defaultValue={p.email} maxLength={254}/></label>
      <label>Điện thoại<input type="tel" name="phone" defaultValue={p.phone || ''} maxLength={40}/></label>
    </div>
    <label>Giới thiệu<textarea name="bio" maxLength={3000} rows={5} defaultValue={p.bio || ''} placeholder="Kinh nghiệm, thế mạnh và định hướng của bạn"/></label>
    <div className="pair">
      <label>Trạng thái tìm việc<select name="readiness" defaultValue={p.readiness}>
        {options({NOT_LOOKING:'Chưa tìm việc',ACTIVELY_LOOKING:'Đang tìm việc',OPEN_TO_OPPORTUNITIES:'Sẵn sàng đón cơ hội',TEMPORARILY_PAUSED:'Tạm dừng'})}
      </select></label>
      <label>Có thể bắt đầu từ<input type="date" name="available" defaultValue={p.available || ''}/></label>
      <label>Số ngày báo trước<input type="number" name="notice" min="0" max="3650" defaultValue={p.notice_days??''}/></label>
      <label>Múi giờ<input name="timezone" maxLength={80} defaultValue={p.timezone||''} placeholder="Asia/Ho_Chi_Minh"/></label>
    </div>
    <label className="tick"><input name="relocation" type="checkbox" defaultChecked={p.relocation}/>Sẵn sàng chuyển nơi ở</label>
    <label className="tick"><input name="onsite" type="checkbox" defaultChecked={p.onsite}/>Có thể làm tại văn phòng</label>
    <button className="primary"><Check/>Lưu hồ sơ</button>
  </form>
}

function Entries({items,kinds,run}:{items:Item[];kinds:string[];run:Run}) {
  const [edit,setEdit]=useState<Item>()
  const [kind,choose]=useState(kinds[0]!)
  const [ongoing,setOngoing]=useState(false)
  const list=items.filter(item=>kinds.includes(item.kind))
  const choices=kind==='WORK'?work:kind==='GOAL'?goals:kinds===needs?degrees:null
  const title=kind==='WORK'?'Đơn vị':kind==='PROJECT'?'Tên dự án':kind==='SALARY'?'Mức lương và kỳ tính':types[kind]
  const description=kind==='WORK'?'Chức danh':kind==='GOAL'?'Cấp bậc':kind==='LINK'?'Địa chỉ liên kết':'Mô tả'
  function begin(item?:Item) {setEdit(item);choose(item?.kind??kinds[0]!);setOngoing(item?.ongoing??false)}
  function save(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data=new FormData(e.currentTarget)
    void run(async()=>{
      await request('/entry',{...Object.fromEntries(data),kind,id:edit?.id,rev:edit?.rev,
        start:data.get('start')||null,ending:data.get('ending')||null,ongoing:kind==='WORK'&&ongoing})
      begin()
    },'Đã lưu thông tin.')
  }
  return <>
    <form className="sheet" key={(edit?.id??'new')+kind+list.length} onSubmit={save}>
      <label>Loại thông tin<select disabled={!!edit} value={kind} onChange={e=>{choose(e.target.value);setOngoing(false)}}>
        {kinds.map(k=><option key={k} value={k}>{types[k]}</option>)}</select></label>
      <label>{title}<input name="name" required maxLength={180} defaultValue={edit?.name}
        placeholder={kind==='SALARY'?'Ví dụ 12 triệu VND gross/tháng':undefined}/></label>
      <label>{description}<textarea name="detail" required={['PROJECT','WORK','LINK'].includes(kind)}
        maxLength={kind==='WORK'?180:2000} rows={2} defaultValue={edit?.detail||''}/></label>
      {choices && <label>{kind==='WORK'?'Loại công việc':kind==='GOAL'?'Hướng gợi ý':'Mức ưu tiên'}
        <select name="option" defaultValue={edit?.option || undefined}>{options(choices)}</select></label>}
      {kind==='PROJECT' && <label>Liên kết dự án<input name="option" type="url" defaultValue={edit?.option||''} maxLength={300}/></label>}
      {['WORK','PROJECT'].includes(kind) && <div className="pair">
        <label>Bắt đầu<input type="date" name="start" defaultValue={edit?.start||''}/></label>
        <label>Kết thúc<input type="date" name="ending" disabled={ongoing} defaultValue={edit?.ending||''}/></label>
      </div>}
      {kind==='WORK' && <label className="tick"><input type="checkbox" checked={ongoing} onChange={e=>setOngoing(e.target.checked)}/>Đang làm việc</label>}
      <div className="row"><button className="primary"><Plus/>{edit?'Lưu thay đổi':'Thêm vào hồ sơ'}</button>
        {edit && <button type="button" onClick={()=>begin()}>Hủy</button>}</div>
    </form>
    {list.map(item=><article key={item.id} className="sheet">
      <small>{types[item.kind]} · {work[item.option] || goals[item.option] || degrees[item.option] || item.option}</small>
      <strong>{item.name}</strong><p>{item.detail}</p>
      {item.start && <p>{item.start} – {item.ongoing?'Hiện tại':item.ending||'Chưa rõ'}</p>}
      <div className="row"><button onClick={()=>{begin(item);window.scrollTo(0,0)}}>Chỉnh sửa</button>
        <button className="danger" onClick={()=>{if(confirm('Gỡ mục này khỏi hồ sơ?'))void run(async()=>{
          await request('/entry',{id:item.id,rev:item.rev,kind:item.kind,remove:true});begin()
        },'Đã gỡ mục.')}}>Gỡ</button></div>
    </article>)}
  </>
}

function Skills({skills,run}:{skills:Skill[];run:Run}) {
  return <section className="sheet">
    <h2>Kỹ năng của bạn</h2>
    <p>Kỹ năng tự khai được lưu riêng, không thay đổi nội dung hoặc bằng chứng trên CV.</p>
    <form key={skills.length} onSubmit={e=>{e.preventDefault();const data=new FormData(e.currentTarget)
      void run(()=>request('/skills',{name:data.get('skill'),learning:data.has('learning')}),'Đã thêm kỹ năng.')}}>
      <label>Tên kỹ năng<input required name="skill" maxLength={80} placeholder="Ví dụ Spring Boot"/></label>
      <label className="tick"><input name="learning" type="checkbox"/>Tôi đang học kỹ năng này</label>
      <button className="primary"><Plus/>Thêm kỹ năng</button>
    </form>
    {['Đã sử dụng','Đang học'].map((label,i)=><div key={label}>
      <h3>{label}</h3><div className="row">
        {skills.filter(s=>s.learning===!!i).map(s=><button key={s.id} aria-label={'Gỡ '+s.name} onClick={()=>void run(()=>
          request('/skills',{id:s.id,rev:s.rev,remove:true}),'Đã gỡ kỹ năng.')}>{s.name}<X/></button>)}
      </div>
    </div>)}
  </section>
}

export function CandidatePage() {
  const [profile,setProfile]=useState<Profile>()
  const [versions,setVersions]=useState<Version[]>([])
  const [tab,setTab]=useState(0)
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const [note,setNote]=useState('')
  async function load() {
    const [data,library]=await Promise.all([request<Profile>(''),request<Version[]>('/resumes')])
    setProfile(data);setVersions(library)
  }
  const pending=versions.some(v=>['QUEUED','RUNNING'].includes(v.parsing))
  useEffect(()=>{
    let current=true
    const reload=()=>void load().catch(e=>{if(current){setProfile(undefined);setError(e.message)}})
    reload()
    const resume=()=>{if(!document.hidden) reload()}
    document.addEventListener('visibilitychange',resume)
    window.addEventListener('pageshow',resume)
    return ()=>{
      current=false
      document.removeEventListener('visibilitychange',resume)
      window.removeEventListener('pageshow',resume)
    }
  },[])
  useEffect(()=>{
    if (!pending || busy) return
    let current=true
    const timer=setTimeout(()=>void request<Version[]>('/resumes').then(rows=>{if(current)setVersions(rows)})
      .catch(e=>{if(current)setError(e.message)}),1800)
    return ()=>{current=false;clearTimeout(timer)}
  },[pending,busy,versions])
  const run:Run=async(action,message)=>{
    setBusy(true);setError('');setNote('')
    try {await action();await load();setNote(message)}
    catch(e){setError((e as Error).message)}
    finally{setBusy(false)}
  }
  const p=profile?.profile
  const checks=[!!p?.bio,!!p?.phone,!!profile?.skills.length,!!profile?.entries.some(i=>background.includes(i.kind)),
    !!profile?.entries.some(i=>i.kind==='GOAL'),!!versions.length]
  const progress=Math.round(100*checks.filter(Boolean).length/checks.length)
  let panel:ReactNode
  if(profile) switch(tab) {
    case 0: panel=<Library versions={versions} run={run} skills={profile.skills.map(s=>s.name)}/>;break
    case 1: panel=<PersonalForm key={profile.profile.rev} p={profile.profile} run={run}/>;break
    case 2: case 4:panel=<Entries key={tab} kinds={tab===2?background:needs} items={profile.entries} run={run}/>;break
    case 3:panel=<Skills skills={profile.skills} run={run}/>;break
  }
  return <>
    <title>Hồ sơ và CV · HireMind</title>
    <header><a href="/"><img src="/mark.svg" alt=""/>HireMind</a><a href="/account/"><ArrowLeft/>Tài khoản</a></header>
    <main key={p?.id??p?.email}>
      {profile && <aside><div className="identity">
        {p?.avatar_id?<img className="avatar" alt="Ảnh đại diện" src={base+'/avatar?v='+p.avatar_id}/>:
          <div className="avatar">{p?.display_name.slice(0,1).toUpperCase()}</div>}
        <div><b>{p?.display_name}</b><p>Ứng viên</p></div>
      </div>
      <div className="meter"><div className="spread"><b>Hoàn thiện hồ sơ</b><b>{progress}%</b></div>
        <progress value={progress} max={100}/>
        <p>{['Giới thiệu','Điện thoại','Kỹ năng','Học vấn hoặc kinh nghiệm','Vị trí','CV'].filter((_,i)=>!checks[i]).join(' · ')||'Đã đủ các mục chính'}</p>
      </div>
      <nav>{sections.map(({title,icon:Icon},i)=><button key={title} disabled={busy} aria-current={tab===i?'page':undefined}
        onClick={()=>{setTab(i);setError('');setNote('')}}><Icon/>{title}<ArrowRight/></button>)}</nav>
      </aside>}
      <section className="content">
        <div className="spread"><h1>{sections[tab]?.title}</h1><small className="privacy"><LockKeyhole/>Riêng tư</small></div>
        {error && <div role="alert">{error} <button onClick={()=>location.reload()}>Tải lại</button></div>}
        {note && <div role="status">{note}</div>}
        {!profile && !error && <p>Đang mở hồ sơ…</p>}
        <fieldset disabled={busy}>{panel}</fieldset>
        <footer>Chỉ dùng dữ liệu giả lập trong môi trường thử nghiệm.</footer>
      </section>
    </main>
  </>
}
