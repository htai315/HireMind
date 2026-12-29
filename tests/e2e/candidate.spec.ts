import { test, expect } from '@playwright/test'
import { createHash, randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const origin=process.env.HM_BASE_URL??'http://127.0.0.1:8080'
const headers={Origin:origin,'X-HM-Request':'1'}
const base='/api/v1/candidate'
const dir=resolve('../fixtures/m0')
const pdf=resolve(dir,'CV-017-v2.pdf')
const docx=resolve(dir,'CV-017-v3.docx')
function sql(statement:string) {
  return execFileSync('docker',['compose','exec','-T','postgres','sh','-c',
    'exec psql -X -Atq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
    {input:statement,encoding:'utf8'}).trim()
}

test('candidate owns immutable CV versions and can revoke parsing independently',async({page},info)=>{
  test.setTimeout(100000)
  page.setDefaultTimeout(12000)
  const owner=randomUUID(), other=randomUUID(), company=randomUUID()
  const ids="'"+owner+"','"+other+"'"
  const secrets=new Map<string,string>()
  function account(user:string) {
    const secret=randomUUID()+randomUUID()
    secrets.set(user,secret)
    const hash=createHash('sha256').update(secret).digest('base64url')
    return `INSERT INTO users(id,email,display_name,state,email_verified_at)
      VALUES ('${user}','${user}@example.test','An','ACTIVE',now());
      INSERT INTO user_roles(user_id,role_id) SELECT '${user}',id FROM roles WHERE code='CANDIDATE';
      INSERT INTO sessions(user_id,active_role_id,token_hash,expires_at)
      SELECT '${user}',id,'${hash}',now()+interval '20 minutes' FROM roles WHERE code='CANDIDATE';`
  }
  const use=(user:string)=>page.context().addCookies([{name:'HM_SESSION',value:secrets.get(user)!,url:origin,httpOnly:true}])
  const button=(name:string)=>page.getByRole('button',{name,exact:true}).click()
  const fill=(name:string,value:string)=>page.getByRole('textbox',{name,exact:true}).fill(value)
  const versions=async()=>(await page.request.get(base+'/resumes')).json()
  const post=(path:string,data:object)=>page.request.post(base+path,{headers,data})
  const upload=(buffer:Buffer)=>page.request.post(base+'/resumes',{headers,multipart:{name:'Test',file:{
    name:'test.pdf',mimeType:'application/pdf',buffer}}})
  const saved=(text:string)=>expect(page.getByRole('status')).toContainText(text)
  page.on('dialog',dialog=>dialog.accept())
  try {
    sql(`BEGIN;${account(owner)}${account(other)}COMMIT;`)
    await use(owner)
    await page.goto('/account/')
    await button('Hồ sơ và CV')
    if(info.project.name==='desktop'){
      await button('Thông tin cá nhân')
      const avatar=await page.locator('header img').screenshot()
      await page.getByLabel('Ảnh đại diện').setInputFiles({name:'avatar.png',mimeType:'image/png',buffer:avatar})
      await saved('Đã cập nhật ảnh')
      expect((await page.request.get(base+'/avatar')).status()).toBe(200)
      await fill('Giới thiệu','Java Backend')
      await fill('Điện thoại','0900000000')
      await page.getByLabel('Trạng thái tìm việc').selectOption('ACTIVELY_LOOKING')
      await button('Lưu hồ sơ')
      await saved('Đã lưu hồ sơ')
      await button('Học vấn và kinh nghiệm')
      await page.getByLabel('Loại thông tin').selectOption('WORK')
      await fill('Đơn vị','Công ty mẫu')
      await fill('Chức danh','Thực tập sinh')
      await button('Thêm vào hồ sơ')
      await saved('Đã lưu thông tin')
      await button('Chỉnh sửa')
      await fill('Chức danh','Kỹ sư')
      await button('Lưu thay đổi')
      await expect(page.getByText('Kỹ sư',{exact:true})).toBeVisible()
      for (const kind of ['EDUCATION','CERTIFICATE','LANGUAGE','LINK']) {
        const detail=kind==='LINK'?'https://example.test/portfolio':'Mô tả'
        expect((await post('/entry',{kind,name:kind,detail})).ok()).toBeTruthy()
      }
      const profile=await (await page.request.get(base)).json()
      expect(profile.profile.readiness).toBe('ACTIVELY_LOOKING')
      expect(profile.entries.map((e:{kind:string})=>e.kind).sort()).toEqual(['CERTIFICATE','EDUCATION','LANGUAGE','LINK','WORK'])
      await button('Nhu cầu tìm việc')
      await fill('Vị trí mong muốn','Backend')
      await button('Thêm vào hồ sơ')
      await saved('Đã lưu thông tin')
      await button('Kỹ năng')
      await fill('Tên kỹ năng','postgres')
      await button('Thêm kỹ năng')
      await expect(page.getByRole('button',{name:'Gỡ PostgreSQL'})).toBeVisible()
      await button('Thư viện CV')
    }
    await page.getByLabel('Tệp CV').setInputFiles(pdf)
    await fill('Tên CV','Hồ sơ Java')
    await button('Lưu CV')
    await saved('Đã thêm CV')
    if(info.project.name==='desktop') await expect(page.getByRole('progressbar')).toHaveAttribute('value','100')
    const first=(await versions())[0]
    expect(first).toMatchObject({version_no:1,parsing:'NOT_STARTED',selected:false})
    const path=base+'/resumes/'+first.version
    expect((await page.request.get(path+'/analysis')).status()).toBe(404)
    await button('Đặt mặc định')
    await saved('Đã đặt phiên bản')
    await button('Đổi tên')
    await fill('Tên mới','Java Backend')
    await button('Lưu tên')
    await saved('Đã đổi tên')
    await page.getByText('Đọc CV và gợi ý kỹ năng',{exact:true}).click()
    await button('Đồng ý và đọc CV')
    await saved('Đã gửi yêu cầu')
    await button('Xem kết quả đọc')
    await expect(page.getByText(/Trang 2 · pdf-/).first()).toBeVisible()
    await button('Thêm Java')
    await saved('Đã xác nhận Java')
    const source=page.locator('.evidence').filter({hasText:'Spring Boot'}).first().getByRole('link')
    const target=await source.getAttribute('href')
    await source.click()
    await expect(page.locator(target!)).toBeVisible()
    const excerpt=page.locator('.excerpt').filter({hasText:'Spring Boot'}).first()
    await excerpt.getByRole('button',{name:'Đưa vào hồ sơ'}).click()
    await fill('Tên mục','SLAS')
    await button('Xác nhận thêm')
    await saved('Đã thêm mục tự khai')
    expect((await (await page.request.get(base)).json()).entries.some((item:{name:string})=>item.name==='SLAS')).toBeTruthy()
    const parsed=await (await page.request.get(path+'/analysis')).json()
    expect(parsed.skills).toHaveProperty('Docker')
    expect(parsed.skills).not.toHaveProperty('Docker Compose')
    expect(JSON.stringify(parsed)).not.toContain('@example.test')
    await button('Thêm phiên bản')
    await page.getByLabel('Tệp CV').setInputFiles(docx)
    await page.getByRole('checkbox',{name:/Cho phép HireMind/}).check()
    await button('Lưu CV')
    await saved('Đã thêm phiên bản')
    await expect.poll(async()=>(await versions())[0].parsing,{timeout:18000}).toBe('SUCCEEDED')
    const [latest,original]=await versions()
    expect(latest).toMatchObject({version_no:2,selected:false})
    expect(original).toMatchObject({version:first.version,selected:true})
    const next=base+'/resumes/'+latest.version
    const result=await (await page.request.get(next+'/analysis')).json()
    expect(Object.keys(result.skills)).toContain('Docker Compose')
    expect((await (await page.request.get(path+'/file')).body()).equals(readFileSync(pdf))).toBeTruthy()
    expect((await (await page.request.get(next+'/file?preview=true')).text())).toContain('Docker Compose')
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy()
    if (process.env.HM_CAPTURE) await page.screenshot({path:info.outputPath('candidate.png')})
    await use(other)
    expect((await page.request.get(base+'/avatar')).status()).toBe(404)
    for (const endpoint of ['/analysis','/file','/file?preview=true'])
      expect((await page.request.get(path+endpoint)).status()).toBe(404)
    expect((await post('/resumes/change',{id:latest.id,rev:latest.rev,action:'archive'})).status()).toBe(409)
    expect(await versions()).toEqual([])
    await use(owner)
    await page.locator('.version').last().getByRole('button',{name:'Thu hồi quyền đọc'}).click()
    await saved('Đã thu hồi')
    expect((await page.request.get(path+'/analysis')).status()).toBe(404)
    expect((await page.request.get(next+'/analysis')).status()).toBe(200)
    expect((await page.request.get(path+'/file')).status()).toBe(200)
    if(info.project.name==='mobile') return
    expect((await upload(Buffer.from('not a pdf'))).status()).toBe(422)
    expect((await upload(Buffer.alloc(10*1024*1024+1))).status()).toBe(413)
    await button('Gỡ khỏi thư viện')
    await saved('Đã gỡ CV')
    expect((await page.request.get(path+'/file')).status()).toBe(404)
    expect((await page.request.get(next+'/analysis')).status()).toBe(404)
    expect((await versions()).every((v:{selected:boolean})=>!v.selected)).toBeTruthy()
    expect((await upload(readFileSync(pdf))).status()).toBe(200)
    const privateVersion=(await versions())[0].version
    expect((await page.request.post('/api/v1/auth/recruiter',{headers,data:{}})).ok()).toBeTruthy()
    sql(`BEGIN;
      INSERT INTO recruiter_profiles(user_id,work_email,verified_at) VALUES ('${owner}','work-${owner}@example.test',now());
      INSERT INTO companies(id,name,verification) VALUES ('${company}','Demo','VERIFIED');
      INSERT INTO memberships(company_id,recruiter_id,state)
      SELECT '${company}',id,'ACTIVE' FROM recruiter_profiles WHERE user_id='${owner}';
      COMMIT;`)
    expect((await page.request.get('/api/v1/company')).status()).toBe(403)
    expect((await page.request.post('/api/v1/auth/switch',{headers,data:{role:'RECRUITER'}})).ok()).toBeTruthy()
    const dashboard=await (await page.request.get('/api/v1/company')).json()
    expect(dashboard.companies).toMatchObject([{id:company,membership:'ACTIVE'}])
    expect(dashboard.history).toEqual([])
    for (const value of [first.version,latest.version,privateVersion,'Java Backend','SLAS','Kỹ sư','0900000000'])
      expect(JSON.stringify(dashboard)).not.toContain(value)
    expect((await page.request.get(base)).status()).toBe(403)
    expect((await page.request.get(base+'/resumes')).status()).toBe(403)
    expect((await page.request.get(base+'/resumes/'+privateVersion+'/file')).status()).toBe(403)
    await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')))
    await expect(page.getByRole('alert')).toBeVisible()
    await expect(page.locator('.version')).toHaveCount(0)
  } finally {
    const keys=sql(`SELECT object_key FROM files WHERE owner_id IN (${ids});`).split(/\r?\n/).filter(Boolean)
    if(keys.length && keys.every(k=>/^(resumes|avatars)\/[a-f0-9-]{36}$/.test(k))) {
      execFileSync('docker',['compose','exec','-T','minio','sh','-ec',
        'mc alias set fixture http://localhost:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >/dev/null; for key do mc rm "fixture/hiremind-private/$key"; done',
        'cleanup',...keys])
    }
    sql(`BEGIN;
      CREATE TEMP TABLE fixture AS SELECT id FROM candidates WHERE user_id IN (${ids});
      DELETE FROM memberships WHERE company_id='${company}';
      DELETE FROM companies WHERE id='${company}';
      DELETE FROM recruiter_profiles WHERE user_id='${owner}';
      DELETE FROM file_access_log WHERE actor_id IN (${ids});
      DELETE FROM skill_evidence WHERE candidate_skill_id IN (SELECT id FROM candidate_skills WHERE candidate_id IN (SELECT id FROM fixture));
      DELETE FROM source_chunks WHERE task_id IN (SELECT id FROM ai_tasks WHERE actor_id IN (${ids}));
      DELETE FROM resume_parse_runs WHERE task_id IN (SELECT id FROM ai_tasks WHERE actor_id IN (${ids}));
      DELETE FROM ai_tasks WHERE actor_id IN (${ids});
      ${['consent_events','consent_grants','resume_defaults','resume_versions','resumes','candidate_skills','preferences','career_goals','profile_items','experiences','projects']
        .map(table=>'DELETE FROM '+table+' WHERE candidate_id IN (SELECT id FROM fixture);').join('\n')}
      DELETE FROM candidates WHERE user_id IN (${ids});
      DELETE FROM files WHERE owner_id IN (${ids});
      DELETE FROM sessions WHERE user_id IN (${ids});
      DELETE FROM user_roles WHERE user_id IN (${ids});
      DELETE FROM users WHERE id IN (${ids});
      COMMIT;`)
  }
})
