import { useState, type FormEvent } from 'react'
import { ArrowRight, ArrowLeft, Eye, EyeOff, LockKeyhole, Mail, Check, LogOut, UserRound, BriefcaseBusiness, ShieldCheck } from 'lucide-react'
import './account.css'

const labels = { CANDIDATE: 'Ứng viên', RECRUITER: 'Nhà tuyển dụng', ADMIN: 'Quản trị viên' }
type Role = keyof typeof labels
type User = { id: string; email: string; displayName: string; activeRole: Role; roles: Role[] }
type Page = 'login' | 'register' | 'forgot' | 'verify' | 'reset' | 'sent' | 'home' | 'link'
const titles = {
  login: 'Đăng nhập', register: 'Tạo tài khoản', forgot: 'Quên mật khẩu',
  verify: 'Hoàn tất đăng ký', reset: 'Đặt mật khẩu mới', sent: 'Kiểm tra hộp thư',
  home: 'Không gian của bạn', link: 'Liên kết Google',
}
const intro = {
  login: 'Chào mừng bạn trở lại HireMind.',
  register: 'Nhận liên kết qua email để đặt mật khẩu và chọn vai trò.',
  forgot: 'Nhập email đã đăng ký bằng mật khẩu để nhận liên kết khôi phục.',
  verify: 'Bạn có thể dùng một tài khoản cho nhiều vai trò.',
  reset: 'Sau khi đổi mật khẩu, bạn cần đăng nhập lại trên mọi thiết bị.',
  sent: 'Nếu địa chỉ phù hợp, bạn sẽ nhận được liên kết dùng một lần trong email. Liên kết có hiệu lực 15 phút.',
  link: 'Xác nhận mật khẩu rồi chọn tài khoản Google có cùng email.',
  home: '',
}

class ApiError extends Error {
  readonly statusCode: number
  constructor(statusCode: number, message: string) { super(message); this.statusCode=statusCode }
}

function api<T>(path: string, data?: object): Promise<T>
async function api(path: string, data?: object): Promise<unknown> {
  const res = await fetch('/api/v1/auth/' + path, {
    method: data ? 'POST' : 'GET', cache: 'no-store',
    headers: { 'Content-Type':'application/json', 'X-HM-Request':'1' },
    body: data ? JSON.stringify(data) : undefined,
  })
  if (!res.ok) {
    const problem = await res.json().catch(() => ({}))
    throw new ApiError(res.status, problem.message || (res.status===429 ? 'Hãy thử lại sau một phút.' : 'Không thể thực hiện yêu cầu.'))
  }
  const content = await res.text()
  return content ? JSON.parse(content) : undefined
}

const params = new URLSearchParams(location.hash.slice(1))
window.addEventListener('hashchange', () => {
  if (/^#(SIGNUP|RESET)=/.test(location.hash)) location.reload()
})
const callback = new URLSearchParams(location.search).get('google')
const verification = params.get('SIGNUP')
const reset = params.get('RESET')
if (location.hash || callback) history.replaceState(null, '', '/account/')
const initial = await Promise.all([
  api<User>('me').catch(err => { if (err.statusCode===401) return null; throw err }),
  api<{google:boolean}>('options'),
]).then(([user,options]) => ({ user, google:options.google, failed:false }))
  .catch(() => ({user:null, google:false, failed:true}))

export function AccountPage() {
  const [user,setUser] = useState<User|null>(initial.user)
  const [page,setPage] = useState<Page>(verification ? 'verify' : reset ? 'reset' : user ? 'home' : 'login')
  const [email,setEmail] = useState('')
  const [password,setPassword] = useState('')
  const [role,setRole] = useState<Role>('CANDIDATE')
  const [visible,show] = useState(false)
  const [busy,setBusy] = useState(false)
  const [notice,setNotice] = useState('')
  const [error,setError] = useState(initial.failed ? 'Không kết nối được máy chủ. Hãy tải lại trang.' :
    callback==='existing' ? 'Email này đã có tài khoản. Hãy đăng nhập bằng mật khẩu rồi chọn Liên kết Google.' :
    callback ? 'Không thể xác nhận tài khoản Google. Hãy thử lại.' : '')

  function go(next:Page, message='') {
    setPage(next)
    setNotice(message)
    setError('')
    show(false)
    setPassword('')
  }

  async function run(action:()=>Promise<void>) {
    if (busy) return
    setBusy(true)
    setError('')
    setNotice('')
    try { await action() }
    catch (err) {
      if (err instanceof ApiError && err.statusCode===401 && page==='home') {
        setUser(null)
        go('login')
      }
      setError(err instanceof ApiError ? err.message : 'Không kết nối được. Hãy thử lại.')
    } finally { setBusy(false) }
  }

  async function refresh() {
    setUser(await api<User>('me'))
    go('home')
  }

  async function google(link=false) {
    const {url} = await api<{url:string}>('google/start',link ? {link,password} : {role})
    location.assign(url)
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data=new FormData(event.currentTarget)
    void run(async()=>{
      if (page==='register' || page==='forgot') {
        await api(page,{email})
        go('sent')
      } else if (page==='login') {
        await api('login',{email,password})
        await refresh()
      } else if (page==='link') {
        await google(true)
      } else {
        await api(page,{token:verification || reset, password,displayName:data.get('displayName'),role})
        go('login',page==='verify' ? 'Email đã xác minh. Bạn có thể đăng nhập.' : 'Mật khẩu đã đổi. Hãy đăng nhập lại.')
      }
    })
  }

  const emailField=['login','register','forgot'].includes(page)
  const pwdField=['login','verify','reset','link'].includes(page)
  const newPassword=page==='verify' || page==='reset'
  return <>
    <title>{titles[page]} · HireMind</title>
    <header><a href="/"><img src="/mark.svg" alt=""/>HireMind</a><a href="/">Trạng thái hệ thống ↗</a></header>
    <main>
      <aside>
        <span className="kicker"><ShieldCheck/> TÀI KHOẢN HIREMIND</span>
        <h2>Một tài khoản.<br/><em>Hai không gian.</em></h2>
        <p>Dùng cùng email để tìm việc và tuyển dụng. Hồ sơ cá nhân và dữ liệu công ty được quản lý riêng.</p>
        <div className="art" aria-hidden="true">
          <div className="orbit"></div>
          <div className="tile left"><UserRound/><strong>Ứng viên</strong><i/><i/></div>
          <div className="tile right"><BriefcaseBusiness/><strong>Nhà tuyển dụng</strong><i/><i/></div>
          <div className="seal"><ShieldCheck/></div>
        </div>
      </aside>
      <section>
        <div className="content">
          {page==='sent' && <Mail className="stamp"/>}
          <h1>{titles[page]}</h1>
          <p>{intro[page]}</p>
          {error && <p role="alert">{error}</p>}
          {notice && <p role="status">{notice}</p>}
          {page==='home' && user ? <>
            <div className="person"><b>{user.displayName}</b><span>{user.email}</span></div>
            <p>Vai trò đã được cấp</p>
            {user.roles.map(r=><button className="role" key={r} aria-pressed={r===user.activeRole}
              disabled={busy || r===user.activeRole} onClick={()=>run(async()=>{ await api('switch',{role:r}); await refresh() })}>
              {labels[r]}{r===user.activeRole ? <><Check/>Đang dùng</> : <ArrowRight/>}
            </button>)}
            {user.activeRole==='CANDIDATE' && <button className="primary" onClick={()=>location.assign('/candidate/')}>
              Hồ sơ và CV<ArrowRight/>
            </button>}
            {user.activeRole==='CANDIDATE' && !user.roles.includes('RECRUITER') &&
              <button disabled={busy} onClick={()=>run(async()=>{ await api('recruiter',{}); await refresh() })}>
                <BriefcaseBusiness/>Đăng ký thêm vai trò tuyển dụng
              </button>}
            {user.activeRole!=='CANDIDATE' && <button className="primary" onClick={()=>location.assign('/company/')}>
              {user.activeRole==='ADMIN'?'Kiểm duyệt doanh nghiệp':'Hồ sơ tuyển dụng'}<ArrowRight/>
            </button>}
            <button onClick={()=>location.assign(user.activeRole==='CANDIDATE'?'/jobs/':'/jobs/manage/')}>
              {user.activeRole==='ADMIN'?'Duyệt tin':user.activeRole==='RECRUITER'?'Quản lý tin':'Tìm việc'}<ArrowRight/>
            </button>
            {user.activeRole==='ADMIN' && <button onClick={()=>location.assign('/applications/?offer-cases=1')}>
              Xác minh hủy sau nhận lời<ArrowRight/>
            </button>}
            {user.activeRole!=='ADMIN' && <button onClick={()=>location.assign('/applications/?notifications=1')}>
              Thông báo<ArrowRight/>
            </button>}
            {user.activeRole!=='ADMIN' && <button onClick={()=>location.assign('/applications/')}>
              {user.activeRole==='CANDIDATE'?'Đơn đã gửi':'Hồ sơ đã nhận'}<ArrowRight/>
            </button>}
            {initial.google && <button disabled={busy} onClick={()=>go('link')}>Liên kết Google</button>}
            <button className="back" disabled={busy} onClick={()=>run(async()=>{
              await api('logout',{}); setUser(null); setEmail(''); go('login','Bạn đã đăng xuất.')
            })}><LogOut/>Đăng xuất</button>
          </> : page!=='sent' && <form onSubmit={submit} key={page}>
            <fieldset disabled={busy}>
              {emailField && <label>Email<div className="input"><Mail/><input type="email" autoComplete="email" required
                value={email} onChange={e=>setEmail(e.target.value)} placeholder="ban@example.test" maxLength={254}/></div></label>}
              {page==='verify' && <label>Tên hiển thị<div className="input"><UserRound/><input name="displayName" autoComplete="name" required maxLength={100}/></div></label>}
              {(page==='verify' || (page==='register' && initial.google)) && <label>{page==='verify' ? 'Vai trò ban đầu' : 'Vai trò khi đăng ký bằng Google'}
                <select value={role} onChange={e=>setRole(e.target.value as Role)}>
                  <option value="CANDIDATE">Ứng viên</option><option value="RECRUITER">Nhà tuyển dụng</option>
                </select></label>}
              {pwdField && <div>
                <label htmlFor="pwd">{newPassword ? 'Mật khẩu mới' : 'Mật khẩu'}</label>
                <div className="input"><LockKeyhole/><input id="pwd" type={visible?'text':'password'} required
                  autoComplete={newPassword?'new-password':'current-password'} value={password} onChange={e=>setPassword(e.target.value)}
                  minLength={newPassword ? 12 : 1} maxLength={128} placeholder={newPassword?'Từ 12 đến 128 ký tự':'Nhập mật khẩu'}/>
                  <button className="icon" type="button" aria-label={visible?'Ẩn mật khẩu':'Hiện mật khẩu'} onClick={()=>show(v=>!v)}>{visible?<EyeOff/>:<Eye/>}</button>
                </div>
              </div>}
              {page==='login' && <button className="forgot" type="button" onClick={()=>go('forgot')}>Quên mật khẩu?</button>}
              <button className="primary" type="submit">{busy?'Đang xử lý…':page==='register'?'Gửi email xác minh':page==='forgot'?'Gửi liên kết':titles[page]}<ArrowRight/></button>
              {(page==='login'||page==='register') && <>
                {initial.google && <button type="button" onClick={()=>run(()=>google())}>Tiếp tục với Google</button>}
                <p className="change">{page==='login'?'Chưa có tài khoản?':'Đã có tài khoản?'} <button type="button" onClick={()=>go(page==='login'?'register':'login')}>{page==='login'?'Đăng ký':'Đăng nhập'}</button></p>
              </>}
            </fieldset>
          </form>}
          {!['login','register','home'].includes(page) && <button className="back" disabled={busy} onClick={()=>go(user?'home':'login')}><ArrowLeft/>{user?'Về tài khoản':'Về đăng nhập'}</button>}
        </div>
      </section>
    </main>
    <footer>Chỉ dùng email và mật khẩu giả lập trong môi trường thử nghiệm.</footer>
  </>
}
