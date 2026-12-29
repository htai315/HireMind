import { useEffect, useState, type FormEvent } from 'react'
import { ArrowLeft, BadgeCheck, Building2, FileDown, RefreshCw, ShieldCheck, UserRound } from 'lucide-react'
import './company.css'

type Profile = { id?: string; work_email?: string; title?: string; phone?: string; verified?: boolean; rev?: number }
type Company = {
  id: string; rev: number; name: string; legal_key: string; about: string; website: string
  verification: string; operation: string; membership: string; representative: string; ready: boolean
  submission: string; review: string; reason: string; proposed_name: string; proposed_key: string
  contact: string; basis: string; document: string; transfer: string; transfer_state: string
  transfer_reason: string; successor: string; proof_basis: string; proof: string
}
type Dashboard = { admin: boolean; accounts:boolean; profile: Profile; companies: Company[]
  history: {state:string; date:string; incoming:boolean}[]
  invitations: { name: string; legal_key: string; state: string }[] }
const states: Record<string,string> = {
  PENDING_VERIFICATION:'Chờ xác minh', VERIFIED:'Đã xác minh', REJECTED:'Đã từ chối',
  NEEDS_REVISION:'Cần bổ sung', PENDING:'Đang chờ', UNDER_REVIEW:'Chờ xét duyệt', SUSPENDED:'Đình chỉ',
  APPROVED:'Đã duyệt', ACTIVE:'Hoạt động', LOCKED:'Đã khóa', REVOKED:'Đã thu hồi',
}
const base='/api/v1/company'
async function request<T>(path='',body?:object): Promise<T> {
  const form=body instanceof FormData
  const response=await fetch(base+path, body ? {
    method:'POST', headers:form ? {'X-HM-Request':'1'} : {'X-HM-Request':'1','Content-Type':'application/json'},
    body:form ? body : JSON.stringify(body),
  } : {})
  const data=await response.json().catch(()=>null)
  if (!response.ok) throw new Error(data?.message ?? (response.status===413 ? 'Tệp quá lớn.' : 'Không thể xử lý yêu cầu.'))
  return data
}

type Submit = (path:string, message:string, extra?:object) => (e:FormEvent<HTMLFormElement>)=>void
function Proof() {
  return <>
    <label>Căn cứ đại diện<textarea required name="basis" maxLength={500} placeholder="Chức danh, số văn bản ủy quyền…"/></label>
    <label>Giấy tờ xác minh · PDF tối đa 5 MB<input name="pdf" type="file" required accept=".pdf,application/pdf"/></label>
  </>
}

function Submission({company:c,submit}:{company?:Company; submit:Submit}) {
  const [code,setCode]=useState(c?.proposed_key || c?.legal_key || '')
  const [result,setResult]=useState('')
  async function check() {
    try {
      const r=await request<{duplicate:boolean}>('/check?code='+encodeURIComponent(code))
      setResult(r.duplicate ? 'Mã đã tồn tại. Liên hệ hỗ trợ để xác minh bàn giao.' : 'Chưa tìm thấy mã trùng.')
    } catch (e) { setResult((e as Error).message) }
  }
  return <form onSubmit={submit('/submit','Hồ sơ đã được gửi để kiểm duyệt.')}>
    {c && <><input type="hidden" name="company" value={c.id}/><input type="hidden" name="rev" value={c.rev}/></>}
    <label>Tên doanh nghiệp<input required name="name" maxLength={180} defaultValue={c?.proposed_name || c?.name}/></label>
    <label>Mã đăng ký<input required name="code" maxLength={60} value={code}
      onChange={e=>{setCode(e.target.value); setResult('')}}/></label>
    {!c && <button type="button" className="light" disabled={!code} onClick={check}>Kiểm tra trùng</button>}
    {result && <p role="status">{result}</p>}
    <label>Đầu mối liên hệ<input required name="contact" maxLength={180} defaultValue={c?.contact || ''}/></label>
    <Proof/>
    <button>Gửi xác minh</button>
  </form>
}

function Review({c,submit}:{c:Company; submit:Submit}) {
  const pending=c.review==='PENDING'
  const canTransfer=c.transfer_state==='UNDER_REVIEW'
  return <>
    {c.document && <div className="block">
      <h3>Hồ sơ pháp lý · {states[c.review]}</h3>
      <p>{c.proposed_name} · {c.proposed_key}<br/>{c.contact}<br/>{c.basis}</p>
      <a href={base+'/documents/'+c.document}><FileDown/>Tải giấy tờ</a>
    </div>}
    {c.proof && <div className="block">
      <h3>Chứng từ bàn giao</h3><p>{c.proof_basis}</p>
      <a href={base+'/documents/'+c.proof}><FileDown/>Tải chứng từ</a>
    </div>}
    <form onSubmit={e=>{
      const action=String(new FormData(e.currentTarget).get('action'))
      const target=action.endsWith('HANDOVER') ? c.transfer : c.submission
      submit('/decision','Đã ghi nhận quyết định.',{company:c.id,rev:c.rev,target})(e)
    }}>
      <label>Quyết định<select name="action" required defaultValue="">
        <option value="" disabled>Chọn thao tác</option>
        {pending && <><option value="VERIFIED">Xác minh doanh nghiệp</option>
          <option value="NEEDS_REVISION">Yêu cầu bổ sung</option><option value="REJECTED">Từ chối</option></>}
        {canTransfer && <option value="APPROVE_HANDOVER">Duyệt bàn giao</option>}
        {c.successor && <option value="REJECT_HANDOVER">Từ chối bàn giao</option>}
        {c.operation==='ACTIVE' ? <option value="SUSPEND">Đình chỉ công ty</option>
          : <option value="RESTORE">Khôi phục hoạt động</option>}
        {c.membership==='ACTIVE' && <option value="REMOVE_MEMBER">Khóa tư cách phụ trách</option>}
      </select></label>
      <label>Lý do<textarea name="reason" required maxLength={500}/></label>
      <button>Ghi quyết định</button>
    </form>
  </>
}

function CompanyCard({c,admin,submit}:{c:Company;admin:boolean;submit:Submit}) {
  const version={company:c.id,rev:c.rev}
  return <section>
    <span className={'badge '+(c.ready?'ok':'')}>{states[c.verification]}</span>
    {c.operation==='SUSPENDED' && <span className="badge">Đình chỉ</span>}
    <h2>{c.name}</h2><p>Mã đăng ký · {c.legal_key}<br/>Phụ trách · {c.representative || 'Chưa có người phụ trách'}</p>
    {c.reason && <p className="block">{states[c.review]} · {c.reason}</p>}
    {c.transfer && <p className="block">Bàn giao · {states[c.transfer_state]}<br/>{c.successor || 'Chưa xác định người nhận'}<br/>{c.transfer_reason}</p>}
    {admin ? <Review c={c} submit={submit}/> : <>
      {c.document && <a href={base+'/documents/'+c.document}><FileDown/>Tải giấy tờ</a>}
      {c.review==='PENDING' && <p>Đang chờ kiểm duyệt hồ sơ pháp lý.</p>}
      {c.review!=='PENDING' && !c.transfer && <details>
        <summary>{c.ready?'Thay đổi pháp lý':'Bổ sung hồ sơ'}</summary>
        <Submission company={c} submit={submit}/>
      </details>}
      {c.ready && <>
        <details><summary>Giới thiệu doanh nghiệp</summary>
          <form onSubmit={submit('/about','Đã lưu thông tin giới thiệu.',version)}>
            <label>Giới thiệu<textarea required maxLength={2000} name="about" defaultValue={c.about || ''}/></label>
            <label>Website<input name="website" type="url" maxLength={300} defaultValue={c.website || ''}/></label>
            <button>Lưu giới thiệu</button>
          </form>
        </details>
        {!c.transfer && c.review!=='PENDING' && <details><summary>Bàn giao công ty</summary>
          <form onSubmit={submit('/invite','Đã gửi yêu cầu. Người nhận cần nộp chứng từ trong không gian tuyển dụng.',version)}>
            <label>Email công việc người nhận<input type="email" required name="email"/></label>
            <label>Lý do bàn giao<textarea name="reason" maxLength={500} required/></label>
            <button>Yêu cầu bàn giao</button>
          </form>
        </details>}
      </>}
    </>}
  </section>
}

type Lookup = {
  account:{id:string; display_name:string; rev:number; state:string; membership:string}
  decisions:{date:string;action:string;reason:string}[]
}
function AccountSearch({refresh}:{refresh:()=>Promise<void>}) {
  const [result,setResult]=useState<Lookup>()
  const [note,setNote]=useState('')
  const user=result?.account
  async function search(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    setNote(''); setResult(undefined)
    try {setResult(await request<Lookup>('/accounts/find',Object.fromEntries(new FormData(e.currentTarget))))}
    catch {setNote('Không tìm thấy tài khoản có thể xử lý.')}
  }
  async function change(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (!user) return
    try {
      await request('/accounts/change',{id:user.id,rev:user.rev,lock:user.state==='ACTIVE',reason:new FormData(e.currentTarget).get('reason')})
      setResult(undefined); setNote('Đã cập nhật tài khoản.'); await refresh()
    } catch {setNote('Không thể cập nhật. Hãy tìm lại tài khoản.')}
  }
  return <section>
    <h2>Quản lý tài khoản</h2>
    <form onSubmit={search}>
      <label>Email đăng nhập<input type="email" required name="email" onChange={()=>setResult(undefined)}/></label>
      <button className="light">Tìm tài khoản</button>
    </form>
    {note && <p>{note}</p>}
    {user && <form onSubmit={change} key={user.id}>
      <h3>{user.display_name} · {states[user.state]}</h3>
      <p>Tư cách tuyển dụng · {states[user.membership] || 'Chưa có'}</p>
      {result?.decisions.map((d,i)=><p key={i}>{new Date(d.date).toLocaleDateString('vi-VN')} · {states[d.action]} · {d.reason}</p>)}
      <p>Khóa tài khoản sẽ thu hồi mọi phiên. Mở khóa không tự cấp lại quyền công ty.</p>
      <label>Lý do xử lý<input required maxLength={500} name="reason"/></label>
      <button>{user.state==='ACTIVE'?'Khóa tài khoản':'Mở khóa tài khoản'}</button>
    </form>}
  </section>
}

const link=new URLSearchParams(location.hash.slice(1)).get('WORK')
window.addEventListener('hashchange',()=>{
  if (location.hash.startsWith('#WORK=')) location.reload()
})
if (link) history.replaceState(null,'',location.pathname)
export function CompanyPage() {
  const [data,setData]=useState<Dashboard>()
  const [message,setMessage]=useState('')
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const [filter,setFilter]=useState('')
  const [token,setToken]=useState(link)
  async function refresh() {
    try {setData(await request<Dashboard>()); setError('')}
    catch (e) {setData(undefined); setError((e as Error).message)}
  }
  useEffect(()=>{ void refresh() },[])
  const submit:Submit=(path,notice,extra)=>(e)=>{
    e.preventDefault()
    const form=new FormData(e.currentTarget)
    const payload=form.has('pdf') ? form : {...Object.fromEntries(form),...extra}
    setBusy(true); setError(''); setMessage('')
    void request(path,payload).then(async()=>{
      setMessage(notice)
      if (path==='/confirm') setToken(null)
      await refresh()
    }).catch(e=>setError(e.message)).finally(()=>{setBusy(false); window.scrollTo(0,0)})
  }
  const p=data?.profile
  const invitation=data?.invitations[0]
  const rows=data?.companies.filter(c=>[c.name,c.legal_key,c.representative,c.successor]
    .join(' ').toLowerCase().includes(filter.trim().toLowerCase()))
  return <>
    <title>Doanh nghiệp · HireMind</title>
    <header><a href="/"><img src="/mark.svg" alt=""/>HireMind</a><a href="/account/"><ArrowLeft/>Tài khoản</a></header>
    <main>
      <div className="heading"><div><small>{data?.admin?'QUẢN TRỊ':'TUYỂN DỤNG'} / DOANH NGHIỆP</small>
        <h1>{data?.admin?'Kiểm duyệt doanh nghiệp':'Hồ sơ tuyển dụng'}</h1></div>
        <button className="light" aria-label="Tải lại" disabled={busy} onClick={()=>{setMessage('');void refresh()}}><RefreshCw/></button>
      </div>
      {error && <p role="alert">{error}</p>}
      {message && !error && <p role="status">{message}</p>}
      {!data && !error && <p>Đang tải…</p>}
      {data && p && <fieldset disabled={busy}>
        {data.admin ? <div className="list">
          <label>Tìm doanh nghiệp hoặc người phụ trách<input type="search" value={filter} onChange={e=>setFilter(e.target.value)}/></label>
          {!rows?.length && <p>Không có doanh nghiệp phù hợp.</p>}
          {data.accounts && <AccountSearch refresh={refresh}/>}
        </div> : <section key={p.rev}>
          <h2><UserRound/>Thông tin cá nhân</h2>
          {p.verified ? <span className="badge ok"><BadgeCheck/>Email đã xác minh</span> :
            <p>Email công việc có thể khác email đăng nhập.</p>}
          {token && !p.verified && <form onSubmit={submit('/confirm','Đã xác minh email công việc.',{token})}>
            <button>Xác nhận email công việc</button>
          </form>}
          <form onSubmit={submit('/profile',p.verified?'Đã lưu hồ sơ. Nếu đổi email, hãy xác minh lại.':'Kiểm tra hộp thư công việc. Liên kết có hiệu lực 15 phút.',{rev:p.rev})}>
            <label>Email công việc<input type="email" required name="email" maxLength={254} defaultValue={p.work_email}/></label>
            <label>Chức danh<input required name="title" maxLength={100} defaultValue={p.title}/></label>
            <label>Điện thoại<input required type="tel" name="phone" maxLength={40} defaultValue={p.phone}/></label>
            <button>{p.verified?'Lưu hồ sơ':'Lưu và gửi thư xác minh'}</button>
          </form>
          {!!data.history.length && <div className="block"><h3>Lịch sử bàn giao</h3>
            {data.history.map((h,i)=><p key={i}>{new Date(h.date).toLocaleDateString('vi-VN')} · {h.incoming?'Tiếp nhận':'Chuyển giao'} · {states[h.state]}</p>)}
          </div>}
        </section>}
        <div className="list">
          {rows?.map(c=><CompanyCard key={c.id+c.rev} c={c} admin={data.admin} submit={submit}/>)}
          {!data.admin && !rows?.length && <section>
            <h2><Building2/>Doanh nghiệp</h2>
            {!p.verified ? <div className="empty"><ShieldCheck/><h3>Xác minh email trước khi tiếp tục</h3>
              <p>Sau khi xác minh, bạn có thể đăng ký doanh nghiệp hoặc tiếp nhận bàn giao.</p></div> : <>
              {invitation && <p className="block">Bàn giao · {invitation.name} · {states[invitation.state]}</p>}
              {invitation?.state!=='UNDER_REVIEW' && <details open={!!invitation}>
                <summary>Tiếp nhận bàn giao</summary>
                <form onSubmit={submit('/claim','Chứng từ đã được gửi để kiểm duyệt.')}>
                  <label>Mã đăng ký doanh nghiệp<input required name="code" defaultValue={invitation?.legal_key}/></label>
                  <Proof/><button>Gửi chứng từ</button>
                </form>
              </details>}
              {!invitation && <details open><summary>Đăng ký doanh nghiệp</summary><Submission submit={submit}/></details>}
            </>}
          </section>}
        </div>
      </fieldset>}
      <footer>Chỉ sử dụng thông tin và giấy tờ giả lập khi thử nghiệm.</footer>
    </main>
  </>
}
