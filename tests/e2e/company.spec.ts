import { test, expect } from '@playwright/test'
import { createHash, randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'

const origin=process.env.HM_BASE_URL ?? 'http://127.0.0.1:8080'
const mail=process.env.HM_MAIL_URL ?? 'http://127.0.0.1:8025'
const base='/api/v1/company'
const headers={Origin:origin,'X-HM-Request':'1'}
function sql(statement:string) {
  return execFileSync('docker',['compose','exec','-T','postgres','sh','-c',
    'exec psql -X -Atq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
    {input:statement,encoding:'utf8'}).trim()
}

test('S17–18 and S28 isolate private evidence and transfer the assignment atomically',async({page},info)=>{
  test.setTimeout(90000)
  page.setDefaultTimeout(9000)
  const admin=randomUUID(), owner=randomUUID(), next=randomUUID()
  const ids=[owner,admin,next].map(x=>"'"+x+"'").join(',')
  const code=owner.replaceAll('-','').toUpperCase()
  const work='work-'+owner+'@example.test'
  const recipient='next-'+next+'@example.test'
  const token=new Map<string,string>()
  const pdf={name:'fixture.pdf',mimeType:'application/pdf',buffer:Buffer.from('%PDF-1.4\n%'+'.'.repeat(40000)+'\n%%EOF')}
  function account(id:string,role:string) {
    const secret=randomUUID()+randomUUID()
    token.set(id,secret)
    const hash=createHash('sha256').update(secret).digest('base64url')
    return `INSERT INTO users(id,email,display_name,state,email_verified_at)
       VALUES ('${id}','${id}@example.test','M103','ACTIVE',now());
      INSERT INTO user_roles(user_id,role_id) SELECT '${id}',id FROM roles WHERE code='${role}';
      INSERT INTO sessions(user_id,active_role_id,token_hash,expires_at)
        SELECT '${id}',id,'${hash}',now()+interval '20 minutes' FROM roles WHERE code='${role}';`
  }
  async function use(id:string) {
    await page.context().addCookies([{name:'HM_SESSION',value:token.get(id)!,url:origin,httpOnly:true}])
  }
  async function open(id:string) {
    await use(id)
    await page.goto('/company/')
    if (id===admin) await page.getByRole('searchbox').fill(code)
  }
  const post=(path:string,data:object)=>page.request.post(base+path,{headers,data})
  const state=async()=>(await (await page.request.get(base)).json()).companies
  const button=(name:string)=>page.getByRole('button',{name,exact:true}).click()
  const fill=(name:string,v:string)=>page.getByLabel(name,{exact:true}).fill(v)
  const success=()=>expect(page.getByRole('status')).toBeVisible()
  const decision=async(action:string)=>{
    await page.getByLabel('Quyết định').selectOption(action)
    await fill('Lý do','Đã kiểm tra chứng từ giả lập')
    await button('Ghi quyết định')
    await success()
    await expect(page.getByLabel('Quyết định')).toHaveValue('')
  }
  const proof=async()=>{
    const visible=page.locator('details[open]')
    await visible.getByLabel('Căn cứ đại diện').fill('Ủy quyền thử nghiệm')
    await visible.getByLabel('Giấy tờ xác minh').setInputFiles(pdf)
  }
  try {
    sql(`BEGIN;
      ${account(owner,'CANDIDATE')}${account(admin,'ADMIN')}${account(next,'RECRUITER')}
      INSERT INTO recruiter_profiles(user_id,work_email,verified_at) VALUES ('${next}','${recipient}',now());
      COMMIT;`)
    await use(admin)
    expect((await page.request.get(base)).status()).toBe(403)
    sql(`INSERT INTO admin_permissions(user_id,permission) VALUES ('${admin}','COMPANY_REVIEW'),('${admin}','ACCOUNT_REVIEW');`)
    await use(owner)
    expect((await page.request.get(base)).status()).toBe(403)
    await page.goto('/account/')
    await button('Đăng ký thêm vai trò tuyển dụng')
    await button('Nhà tuyển dụng')
    await button('Hồ sơ tuyển dụng')
    await fill('Email công việc',work)
    await fill('Chức danh','Nhân sự')
    await fill('Điện thoại','0000000000')
    await button('Lưu và gửi thư xác minh')
    await success()
    token.set(owner,(await page.context().cookies()).find(c=>c.name==='HM_SESSION')!.value)
    const upload=()=>page.request.post(base+'/submit',{headers,multipart:{pdf,name:'Demo',code,contact:'Lan',basis:'Mẫu'}})
    expect((await upload()).status()).toBe(403)
    let link=''
    await expect.poll(async()=>{
      const list=await page.request.get(mail+'/api/v1/search',{params:{query:'to:'+work}})
      for (const message of (await list.json()).messages) {
        const m=await (await page.request.get(mail+'/api/v1/message/'+message.ID)).json()
        link=m.Text.split(/\r?\n/).find((s:string)=>s.startsWith(origin+'/company/#WORK=')) || ''
        if (link) return true
      }
      return false
    }).toBe(true)
    await page.goto(link)
    await button('Xác nhận email công việc')
    await expect(page.getByText('Email đã xác minh',{exact:true})).toBeVisible()
    await page.reload()
    expect((await post('/confirm',{token:link.split('=')[1]})).status()).toBe(422)
    await fill('Tên doanh nghiệp','Doanh nghiệp thử')
    await fill('Mã đăng ký',code)
    await button('Kiểm tra trùng')
    await expect(page.getByText('Chưa tìm thấy mã trùng.')).toBeVisible()
    await fill('Đầu mối liên hệ','Lan')
    await proof()
    await button('Gửi xác minh')
    await expect(page.getByText('Chờ xác minh',{exact:true})).toBeVisible()
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy()
    const c=(await state())[0]
    const doc=base+'/documents/'+c.document
    expect((await (await page.request.get(doc)).body()).equals(pdf.buffer)).toBeTruthy()
    await use(next)
    expect((await page.request.get(doc)).status()).toBe(403)
    expect((await upload()).status()).toBe(409)
    expect(await state()).toEqual([])
    await open(admin)
    expect((await page.request.get(doc)).status()).toBe(200)
    await decision('NEEDS_REVISION')
    await open(owner)
    await page.getByText('Bổ sung hồ sơ',{exact:true}).click()
    await proof()
    await button('Gửi xác minh')
    await expect(page.getByText('Chờ xác minh',{exact:true})).toBeVisible()
    expect((await state())[0].document).not.toBe(c.document)
    await open(admin)
    await decision('VERIFIED')
    expect((await post('/decision',{company:c.id,target:c.submission,rev:c.rev,action:'VERIFIED',reason:'stale'})).status()).toBe(409)
    await open(owner)
    await fill('Chức danh','Trưởng phòng')
    await button('Lưu hồ sơ')
    await success()
    await page.getByText('Giới thiệu doanh nghiệp',{exact:true}).click()
    await fill('Giới thiệu','Nội dung thử')
    await button('Lưu giới thiệu')
    await expect(page.getByText('Đã lưu thông tin giới thiệu.')).toBeVisible()
    expect((await state())[0].about).toBe('Nội dung thử')
    await page.getByText('Bàn giao công ty',{exact:true}).click()
    await fill('Email công việc người nhận',recipient)
    await fill('Lý do bàn giao','Thay đổi người phụ trách')
    await button('Yêu cầu bàn giao')
    await success()
    await open(next)
    await proof()
    await button('Gửi chứng từ')
    await expect(page.getByText(/Bàn giao .*Chờ xét duyệt/)).toBeVisible()
    await open(admin)
    await decision('APPROVE_HANDOVER')
    await use(owner)
    expect(await state()).toEqual([])
    expect((await page.request.get(doc)).status()).toBe(403)
    await open(next)
    await expect(page.getByText('Bàn giao công ty',{exact:true})).toBeVisible()
    expect((await state())[0]).toMatchObject({ready:true,representative:recipient,document:null})
    expect((await page.request.get(doc)).status()).toBe(403)
    if (process.env.HM_CAPTURE) await page.screenshot({path:info.outputPath('company.png'),fullPage:true})
    expect(sql(`SELECT count(*) FROM memberships WHERE company_id='${c.id}' AND state='ACTIVE';`)).toBe('1')
    await open(admin)
    await fill('Email đăng nhập',next+'@example.test')
    await button('Tìm tài khoản')
    await fill('Lý do xử lý','Thử thu quyền')
    await button('Khóa tài khoản')
    await expect(page.getByText('Đã cập nhật tài khoản.')).toBeVisible()
    await expect(page.getByText(/Chưa có người phụ trách/)).toBeVisible()
    await button('Tìm tài khoản')
    await fill('Lý do xử lý','Thử mở lại')
    await button('Mở khóa tài khoản')
    await expect(page.getByText('Đã cập nhật tài khoản.')).toBeVisible()
    await use(next)
    expect((await page.request.get(base)).status()).toBe(401)
    expect(sql(`SELECT count(*) FROM recruiting_companies WHERE company_id='${c.id}';`)).toBe('0')
    // A vacancy needs a new proof and a new decision, even for a past representative.
    await open(owner)
    await page.getByText('Đăng ký doanh nghiệp',{exact:true}).click()
    await page.getByText('Tiếp nhận bàn giao',{exact:true}).click()
    await fill('Mã đăng ký doanh nghiệp',code)
    await proof()
    await button('Gửi chứng từ')
    await expect(page.getByText(/Bàn giao .*Chờ xét duyệt/)).toBeVisible()
    await open(admin)
    await decision('APPROVE_HANDOVER')
    await decision('REMOVE_MEMBER')
    await expect(page.getByText(/Chưa có người phụ trách/)).toBeVisible()
    await use(owner)
    expect(await state()).toEqual([])
    expect((await page.request.get('/api/v1/auth/me')).status()).toBe(200)
    expect((await page.request.get(doc)).status()).toBe(403)
  } finally {
    const keys=sql(`SELECT object_key FROM files WHERE owner_id IN (${ids});`).split('\n').filter(Boolean)
    if (keys.length && keys.every(k=>/^verification\/[a-f0-9-]{36}$/.test(k))) {
      execFileSync('docker',['compose','exec','-T','minio','sh','-ec',
        'mc alias set fixture http://localhost:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >/dev/null; for key do mc rm "fixture/hiremind-private/$key"; done',
        'cleanup',...keys])
    }
    sql(`BEGIN;
      DELETE FROM audit_entries WHERE actor_id IN (${ids});
      DELETE FROM audit_entries WHERE resource_type='membership' AND resource_id IN (
        SELECT id FROM memberships WHERE company_id IN (SELECT id FROM companies WHERE legal_key='${code}'));
      DELETE FROM company_review_decisions WHERE reviewer_id='${admin}';
      DELETE FROM handover_proofs WHERE file_id IN (SELECT id FROM files WHERE owner_id IN (${ids}));
      DELETE FROM handovers WHERE company_id IN (SELECT id FROM companies WHERE legal_key='${code}');
      DELETE FROM memberships WHERE recruiter_id IN (SELECT id FROM recruiter_profiles WHERE user_id IN (${ids}));
      DELETE FROM verification_documents WHERE file_id IN (SELECT id FROM files WHERE owner_id IN (${ids}));
      DELETE FROM company_verifications WHERE submitted_by IN (${ids});
      DELETE FROM companies WHERE legal_key='${code}';
      DELETE FROM files WHERE owner_id IN (${ids});
      DELETE FROM recruiter_profiles WHERE user_id IN (${ids});
      DELETE FROM verification_tokens WHERE user_id IN (${ids});
      DELETE FROM admin_permissions WHERE user_id IN (${ids});
      DELETE FROM sessions WHERE user_id IN (${ids});
      DELETE FROM user_roles WHERE user_id IN (${ids});
      DELETE FROM users WHERE id IN (${ids});
      COMMIT;`)
  }
})
