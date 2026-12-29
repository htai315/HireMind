import { useEffect, useReducer, useRef, useState } from 'react'
import { ArrowUpRight, BadgeCheck, Banknote, BriefcaseBusiness, MapPin, RotateCcw, Send, SlidersHorizontal, Sparkles } from 'lucide-react'
import { Compare } from './Compare'
import { Admin, Application, Notice, Recruiter, type Props } from './Workflow'
import { canApply, filterJob, fixture, initial, jobVersion, reduce, type Role } from './model'

const roles: [Role,string,string][] = [
  ['an','An','Ứng viên'], ['lan','Lan','Nhà tuyển dụng'], ['minh','Minh','Quản trị viên'],
  ['repB','Công ty B','Nhà tuyển dụng'], ['guest','Khách','Chưa đăng nhập'],
]
const { job, examples } = fixture
type Modal = 'apply'|'match'|'filter'
const choices = {
  INCLUDE:'Giữ lại', BELOW_MINIMUM:'Dưới mức tối thiểu', UNKNOWN:'Chưa đủ thông tin', INACTIVE:'Ẩn vì tạm dừng',
}

function Dialog({s, send, mode, close}: Props & { mode:Modal; close:()=>void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const [consent,setConsent] = useState(false)
  useEffect(()=>{
    const dialog = ref.current!
    dialog.showModal()
    return ()=>dialog.close()
  },[])
  const version = jobVersion(s)
  return <dialog aria-labelledby="dialog-title" ref={ref} onCancel={close}>
    {mode==='filter' ? <>
      <h2 id="dialog-title">So sánh tin mẫu</h2>
      <p>Hà Nội · Tối thiểu 10 triệu gross/tháng. RAG là ưu tiên, không phải yêu cầu bắt buộc.</p>
      {fixture.searchExamples.map(row=><div className="review" key={row.company}>
        <b>{row.company}</b><div>{row.title}<p>{row.floor && row.ceiling ? row.floor/1e6+'–'+row.ceiling/1e6+' triệu' : 'Thỏa thuận'}</p></div>
        <span className="hint">{choices[filterJob(row)]}</span>
      </div>)}
    </> : mode==='match' ? <>
      <h2 id="dialog-title"><Sparkles/>Đối chiếu riêng cho An</h2>
      <p>Dùng CV v2 và tiêu chí cá nhân để kiểm tra sáu yêu cầu của JD v3. Chỉ An thấy kết quả. Bạn có thể thu quyền bất cứ lúc nào.</p>
      <p>Bản mẫu dùng kết quả viết sẵn. Bạn vẫn có thể nộp hồ sơ nếu bỏ qua.</p>
    </> : <>
      <h2 id="dialog-title">Kiểm tra trước khi nộp</h2>
      <p>Công ty A sẽ thấy bản CV và liên hệ dưới đây. Đổi CV sau đó không làm thay đổi đơn.</p>
      <div className="callout">
        <h3>{job.title}</h3>
        <p>CV v{s.cv} · JD v{version}</p>
        <p>{s.cv===2 ? examples.original.contact : examples.reapply.contact}</p>
      </div>
      <label className="check"><input type="checkbox" checked={consent} disabled={!s.ai}
        onChange={e=>setConsent(e.target.checked)}/>Cho phép công ty A phân tích bằng AI trên đơn này (tùy chọn).</label>
      {!s.ai && <p>AI đang tắt. Bạn vẫn có thể nộp bình thường.</p>}
    </>}
    <div className="inline">
      <button onClick={close}>{mode==='filter' ? 'Đóng' : 'Để sau'}</button>
      {mode!=='filter' && <button className="primary" onClick={()=>{
        send(mode==='apply' ? {type:'submit',cv:s.cv,jd:version,consent} : {type:'grant'})
        close()
      }}>{mode==='apply' ? 'Xác nhận nộp' : 'Cho phép đối chiếu'}</button>}
    </div>
  </dialog>
}

function Job({s,send}: Props) {
  const [modal, setModal] = useState<Modal|null>(null)
  const version = jobVersion(s)
  const an = s.role==='an'
  const matchable = s.ai && s.cv===2 && version===3
  if (s.restricted || !version) return <>
    <Notice title="Tin hiện không khả dụng" message="Kiểm tra trạng thái duyệt ở vai Minh."/>
    {an && <Application s={s} send={send}/>}
  </>
  return <>
    <section className="card hero">
      <div className="logo" aria-hidden="true">A</div>
      <div className="summary">
        <div className="inline company">Công ty A <BadgeCheck/> <span>JD v{version}</span></div>
        <h1>{job.title}</h1>
        <div className="inline details">
          <span><MapPin/>{job.city}</span><span><Banknote/>12–16 triệu gross/tháng</span><span><BriefcaseBusiness/>{job.level}</span>
        </div>
      </div>
      {an && <div className="inline controls">
        {matchable && <button onClick={()=> s.match ? send({type:'revoke'}) : setModal('match')}>
          <Sparkles/>{s.match ? 'Thu quyền đối chiếu' : 'Đối chiếu CV'}
        </button>}
        {canApply(s) && <button className="primary" onClick={()=>setModal('apply')}>
          <Send/>{s.closed.length ? 'Nộp lại' : 'Nộp hồ sơ'}
        </button>}
      </div>}
    </section>
    {an && <Application s={s} send={send}/>}
    {an && s.closed.filter(record=>record.id!==s.application?.id).map(record=>
      <p className="receipt" key={record.id}>{record.id} · Đã rút · CV v{record.cv} · JD v{record.jd}</p>)}
    {an && version>=3 ? <>
      <div className="inline between toolbar">
        <span>{s.match ? 'Kết quả riêng của An' : !s.ai ? 'AI đang tắt · Bạn vẫn có thể nộp hồ sơ' :
          matchable ? 'Xem trước khi ứng tuyển' : 'Đối chiếu mẫu chỉ có cho CV v2 và JD v3'}</span>
        <button className="bare" onClick={()=>setModal('filter')}><SlidersHorizontal/>So sánh tin</button>
      </div>
      <Compare s={s} send={send} current={version}/>
    </> : <div className="card padded">
      <h2>Thông tin tuyển dụng</h2>
      <p>{job.versions.find(v=>v.version===version)?.summary ?? 'JD v4 dành cho kịch bản nộp lại. Điều kiện chi tiết đang được mô phỏng.'}</p>
      <p>{an ? 'Minh cần duyệt JD v3 để mở kịch bản nộp mẫu.' : 'Đổi sang An để xem CV và nộp hồ sơ.'}</p>
    </div>}
    {modal && <Dialog s={s} send={send} mode={modal} close={()=>setModal(null)}/>}
  </>
}

export function Demo() {
  const [s,send] = useReducer(reduce, undefined, initial)
  const [run,setRun] = useState(0)
  const role = roles.find(([id])=>id===s.role)!
  return <>
    <header><div className="container topbar">
      <a className="brand" href="/" title="Trạng thái hệ thống"><img src="/mark.svg" width="34" height="34" alt=""/>HireMind</a>
      <nav aria-label="Đổi vai">{roles.map(([id,name,desc])=>
        <button key={id} title={desc} aria-pressed={s.role===id} onClick={()=>send({type:'role',role:id})}>{name}</button>
      )}</nav>
      <div className="inline utilities">
        <button className="bare" aria-pressed={s.ai} onClick={()=>send({type:'ai'})}><span className="switch"/>AI {s.ai?'bật':'tắt'}</button>
        <button className="bare" onClick={()=>{send({type:'reset'}); setRun(value=>value+1)}}><RotateCcw/>Làm lại</button>
      </div>
    </div></header>
    <main className="container" key={run+'-'+s.role}>
      <div className="context"><b>M0 · BẢN MẪU</b><span>{role[2]} / {role[1]}</span></div>
      {s.role==='repB' ? <Notice title="Không có quyền truy cập" message="Công ty B không được xem hồ sơ ứng tuyển của công ty A."/>
        : s.role==='minh' ? <Admin s={s} send={send}/>
        : s.role==='lan' ? <Recruiter s={s} send={send}/> : <Job s={s} send={send}/>}
    </main>
    <footer className="container inline between">
      <span>Dữ liệu giả lập · Chỉ giữ thao tác trong tab này đến khi tải lại.</span>
      <a href="/">Trạng thái hệ thống <ArrowUpRight/></a>
    </footer>
  </>
}
