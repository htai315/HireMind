import { test, expect } from '@playwright/test'
import { createHash, randomUUID } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { execFileSync } from 'node:child_process'

const origin=process.env.HM_BASE_URL??'http://127.0.0.1:8080'
function sql(statement:string) {
  return execFileSync('docker',['compose','exec','-T','postgres','sh','-c',
    'exec psql -X -Atq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
    {input:statement,encoding:'utf8'}).trim()
}

test('S01–03 S11–12 S20–21 S29 search and submit with immutable JD and CV versions',async({page},info)=>{
  test.setTimeout(120000)
  page.setDefaultTimeout(9000)
  const candidate=randomUUID(),company=randomUUID(),admin=randomUUID(),owner=randomUUID()
  const tag='Cloud'+company.slice(0,8)
  const title='Kỹ sư nền tảng '+tag
  const secrets=new Map<string,string>()
  function account(user:string,role:string){
    const secret=randomUUID()+randomUUID()
    secrets.set(user,secret)
    const hash=createHash('sha256').update(secret).digest('base64url')
    return `INSERT INTO users(id,email,display_name,state,email_verified_at)
        VALUES ('${user}','${user}@example.test','M2','ACTIVE',now());
      INSERT INTO user_roles(user_id,role_id) SELECT '${user}',id FROM roles WHERE code='${role}';
      INSERT INTO sessions(user_id,active_role_id,token_hash,expires_at)
        SELECT '${user}',id,'${hash}',now()+interval '20 minutes' FROM roles WHERE code='${role}';`
  }
  const use=(user:string)=>page.context().addCookies([{name:'HM_SESSION',value:secrets.get(user)!,url:origin,httpOnly:true}])
  const click=(name:string)=>page.getByRole('button',{name,exact:true}).click()
  const fill=(name:string,value:string)=>page.getByLabel(name,{exact:true}).fill(value)
  const fit=async()=>expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy()
  const capture=async(name:string)=>{
    await fit()
    if(process.env.HM_CAPTURE) await page.screenshot({path:info.outputPath(name+'.png'),scale:'css'})
  }
  page.on('dialog',d=>d.accept())
  try {
    sql(`BEGIN;${account(owner,'RECRUITER')}${account(admin,'ADMIN')}${account(candidate,'CANDIDATE')}
      INSERT INTO companies(id,name,verification) VALUES ('${company}','Công nghệ Sao Mai ${tag}','VERIFIED');
      INSERT INTO recruiter_profiles(id,user_id,work_email,verified_at) VALUES ('${owner}','${owner}','work${owner}@example.test',now());
      INSERT INTO memberships(company_id,recruiter_id,state) VALUES ('${company}','${owner}','ACTIVE');
      INSERT INTO admin_permissions(user_id,permission) VALUES ('${admin}','JOB_REVIEW');
      COMMIT;`)
    await use(owner)
    await page.goto('/account/')
    await click('Quản lý tin')
    await page.getByRole('link',{name:'Tạo tin'}).click()
    await fill('Tiêu đề tin',title)
    await fill('Vị trí','Backend')
    await fill('Kinh nghiệm','Không yêu cầu kinh nghiệm')
    await fill('Hạn nhận hồ sơ',new Date(Date.now()+7*86400000).toISOString().slice(0,16))
    await expect(page.getByRole('status')).toContainText('Đã lưu nháp')
    await capture('editor')
    await page.reload()
    await expect(page.getByLabel('Tiêu đề tin')).toHaveValue(title)
    await click('Tiếp theo')
    await page.getByLabel('Công bố lương').selectOption('RANGE')
    await page.getByLabel('Cơ sở lương').selectOption('GROSS')
    await fill('Sàn lương (VND)','8000000')
    await fill('Trần lương (VND)','15000000')
    await fill('Địa điểm văn phòng','Hà Nội, Đà Nẵng')
    await click('Tiếp theo')
    await fill('Mô tả công việc','Phát triển ứng dụng cho hệ thống bán lẻ.')
    await click('Tiếp theo')
    await fill('Yêu cầu bắt buộc','Java | Kotlin\n2: Spring Boot | PostgreSQL')
    await fill('Ưu tiên','Docker Compose\nKafka')
    await click('Tiếp theo')
    await fill('Phúc lợi','Bảo hiểm')
    await click('Tiếp theo')
    await click('Xác nhận và gửi duyệt')
    await expect(page.getByText('v1 · Chờ duyệt',{exact:true}).first()).toBeVisible()
    const detail=page.url(),jobId=new URL(detail).searchParams.get('id')
    const path='/api/v1/jobs/'+jobId
    await page.context().clearCookies()
    expect((await page.request.get(path)).status()).toBe(404)
    expect((await page.request.get('/api/v1/jobs/manage')).status()).toBe(401)
    await use(admin)
    await page.goto('/jobs/manage/?filter=PUBLISH')
    await page.getByRole('link',{name:new RegExp(tag)}).click()
    await capture('review')
    await click('Duyệt công bố')
    await expect(page.getByText('Đang tuyển',{exact:true})).toBeVisible()
    await page.context().clearCookies()
    await page.goto('/jobs/')
    await fill('Từ khóa','nen tang '+tag)
    await fill('Địa điểm','ha noi')
    if(info.project.name==='mobile') await click('Bộ lọc')
    await fill('Kỹ năng','Java')
    await click('Tìm việc')
    await expect(page.getByRole('link',{name:new RegExp(tag)})).toBeVisible()
    await capture('jobs')
    if(info.project.name==='mobile') await page.getByRole('button',{name:/^Bộ lọc/}).click()
    await fill('Lương tối thiểu (VND)','10000000')
    await click('Áp dụng bộ lọc')
    await expect(page.getByText('Chưa tìm thấy việc phù hợp')).toBeVisible()
    if(info.project.name==='mobile') await page.getByRole('button',{name:/^Bộ lọc/}).click()
    await fill('Lương tối thiểu (VND)','8000000')
    await click('Áp dụng bộ lọc')
    await page.getByRole('link',{name:new RegExp(tag)}).click()
    await expect(page.getByText('Bảo hiểm')).toBeVisible()
    await fit()
    const mobile=info.project.name==='mobile'
    const offline=mobile && process.env.HM_OFFLINE_CASE==='1'
    const pdf=resolve('../fixtures/m0/CV-017-v2.pdf')
    const docx=resolve('../fixtures/m0/CV-017-v3.docx')
    const headers={Origin:origin,'X-HM-Request':'1'}
    const cvPath='/api/v1/candidate/resumes'
    const resumes=async()=>(await page.request.get(cvPath)).json()
    await use(candidate)
    if(!offline) {
      const original=page.url()
      if(process.env.HM_EXPECT_EMBEDDINGS) {
        await expect.poll(()=>Number(sql(`SELECT count(*) FROM job_embeddings e JOIN public_jobs p
          ON e.version_id=p.version_id WHERE p.id='${jobId}'`)),{timeout:45000,intervals:[900,1800]}).toBeGreaterThan(1)
      }
      await page.goto('/jobs/?company='+tag)
      await page.getByLabel('Cách tìm').selectOption('hybrid')
      await fill('Từ khóa',process.env.HM_EXPECT_EMBEDDINGS?'software engineering':'Java')
      await click('Tìm việc')
      const card=page.locator('.job-hit').filter({hasText:tag})
      await expect(card).toHaveCount(1,{timeout:12000})
      if(process.env.HM_EXPECT_EMBEDDINGS)await card.getByText('Xem căn cứ tìm kiếm').click()
      await click('Lưu việc')
      await expect(card.getByRole('button',{name:'Đã lưu'})).toBeVisible()
      await page.getByRole('link',{name:'Việc đã lưu (1)'}).click()
      await expect(card).toHaveCount(1)
      sql(`INSERT INTO career_goals(candidate_id,target_position,mode)
        SELECT id,'Java','TARGET' FROM candidates WHERE user_id='${candidate}';`)
      await page.getByText('Bật gợi ý cá nhân',{exact:true}).click()
      await click('Cho phép gợi ý theo hồ sơ')
      await page.getByRole('link',{name:'Gợi ý cho tôi'}).click()
      await expect(card).toHaveCount(1,{timeout:12000})
      await card.getByText('Vì sao có gợi ý này?').click()
      await capture('recommend')
      await card.getByRole('button',{name:'Gợi ý hữu ích'}).click()
      await expect(card.getByRole('button',{name:'Gợi ý hữu ích'})).toHaveAttribute('aria-pressed','true')
      await card.getByText('Ẩn tin hoặc công ty').click()
      await card.getByLabel('Lý do ẩn').selectOption('LOCATION')
      await card.getByRole('button',{name:'Ẩn tin',exact:true}).click()
      await expect(card).toHaveCount(0)
      await page.reload()
      await page.getByText('Đã ẩn (1)').click()
      await expect(card).toHaveCount(0)
      await click('Bỏ ẩn')
      await expect(card).toHaveCount(1)
      await page.getByText('Quản lý quyền gợi ý').click()
      await click('Thu hồi quyền gợi ý')
      await expect(page.getByText('Bật gợi ý cá nhân',{exact:true})).toBeVisible()
      await expect(card).toHaveCount(0)
      await page.goto(original)
    }
    if(!mobile){
      const file={name:'sample.pdf',mimeType:'application/pdf',buffer:readFileSync(pdf)}
      expect((await page.request.post(cvPath,{headers,multipart:{file,name:'Hồ sơ Backend'}})).ok()).toBeTruthy()
      const first=(await resumes())[0]
      expect((await page.request.post(cvPath,{headers,multipart:{file:{...file,name:'Backend-v2.pdf'},
        resume:first.id,rev:first.rev,parse:true}})).ok()).toBeTruthy()
      await expect.poll(async()=>(await resumes())[0].parsing,{timeout:15000}).toBe('SUCCEEDED')
      // Kafka exists only in the profile. It is not evidence in the submitted CV.
      sql(`WITH declared AS (
        INSERT INTO candidate_skills(candidate_id,skill_id)
        SELECT c.id,s.id FROM candidates c CROSS JOIN skills s
        WHERE c.user_id='${candidate}' AND s.normalized_name='kafka' RETURNING id
      ) INSERT INTO skill_evidence(candidate_skill_id,kind) SELECT id,'SELF_DECLARED' FROM declared;`)
      await click('Đối chiếu CV với JD')
      await page.getByText('Kiểm tra địa điểm và mức lương').click()
      await fill('Địa điểm mong muốn','Hà Nội')
      await fill('Lương gross tối thiểu mỗi tháng (VND)','7000000')
      await expect(page.getByText('Đạt mức lương mong muốn')).toBeVisible()
      await expect(page.getByText('Trùng địa điểm văn phòng')).toBeVisible()
      await page.getByLabel('CV để đối chiếu').selectOption((await resumes())[0].version)
      await click('Cho phép và đối chiếu')
      const report=page.locator('.match-report')
      await expect(report).toBeVisible({timeout:40000})
      if(process.env.HM_EXPECT_EMBEDDINGS)await expect(report).toContainText('MiniLM')
      await expect(report).toContainText('JD xác nhận không yêu cầu kinh nghiệm')
      await expect(report).toContainText('Java · Có đề cập')
      await expect(report).toContainText('Spring Boot · Có mô tả sử dụng')
      await expect(report).toContainText('PostgreSQL · Có mô tả sử dụng')
      await expect(report.locator('article').filter({hasText:'Docker Compose'})).toContainText('Cần làm rõ')
      await expect(report.locator('article').filter({hasText:'Kafka'})).toContainText('Chưa có bằng chứng')
      await report.getByText(/Xem bằng chứng · Trang 2/).first().click()
      await expect(report.locator('blockquote:visible').first()).toContainText('Spring Boot, PostgreSQL')
      await capture('personal-match')
      const privateId=(await (await page.request.get('/api/v1/matches')).json())[0].id
      await use(owner)
      expect((await page.request.get('/api/v1/matches/'+privateId)).status()).toBe(404)
      await use(candidate)
      await click('Thu hồi đối chiếu')
      await expect(report).toHaveCount(0)
      expect((await page.request.get('/api/v1/matches/'+privateId)).status()).toBe(404)
      await click('Đóng đối chiếu')
    }
    await click('Ứng tuyển')
    if(!mobile){
      await expect(page.getByLabel('Email liên hệ')).toBeVisible()
      await use(owner)
      await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')))
      await expect(page.getByText(/Phiên đã thay đổi/)).toBeVisible()
      await expect(page.getByLabel('Email liên hệ')).toHaveCount(0)
      await use(candidate)
      await click('Ứng tuyển')
    }
    if(mobile){
      await fill('Tên CV','Hồ sơ ứng tuyển')
      await page.getByLabel('Tệp PDF hoặc DOCX').setInputFiles(docx)
      await click('Lưu và chọn CV')
      await expect(page.getByRole('button',{name:'Tải CV mới'})).toBeVisible()
      if(!offline)await page.getByLabel(/Cho phép công ty dùng AI/).check()
    } else {
      await page.getByLabel('Phiên bản CV').selectOption((await resumes())[0].version)
    }
    await fill('Điện thoại (tùy chọn)','0900000000')
    await fill('Thư giới thiệu (tùy chọn)','Tôi quan tâm đến vị trí Backend.')
    await click('Xem trước hồ sơ')
    await expect(page.getByRole('button',{name:'Xác nhận nộp'})).toBeDisabled()
    if(mobile) {
      await click('Xem tệp sắp gửi')
      await expect(page.frameLocator('iframe').locator('body')).toContainText('Docker Compose')
      await click('Ẩn tệp')
    }
    await page.getByLabel(/Tôi xác nhận gửi/).check()
    await capture('confirm')
    await click('Xác nhận nộp')
    await expect(page.getByText('Đã nộp',{exact:true})).toBeVisible()
    await capture('receipt')
    await page.getByRole('link',{name:'Danh sách đơn'}).click()
    await page.getByLabel('Lọc trạng thái').selectOption('APPLIED')
    await page.getByRole('link',{name:new RegExp(tag)}).click()
    await expect(page.getByText(/Đã nhận hồ sơ/)).toBeVisible()
    const appId=new URL(page.url()).searchParams.get('id')
    const receipt='/api/v1/applications/'+appId
    const snapshot=await (await page.request.get(receipt)).json()
    expect(snapshot).toMatchObject({jd_number:1,cv_number:mobile?1:2,allowed:mobile&&!offline,phone:'0900000000'})
    if(offline){
      expect(sql(`SELECT count(*) FROM ai_tasks WHERE actor_id IN ('${candidate}','${owner}');`)).toBe('0')
      await use(owner)
      expect(await (await page.request.get(receipt+'/preview')).text()).toContain('Docker Compose')
      return
    }
    if(mobile) {
      const link=page.url()
      await use(owner)
      await page.goto(link)
      await click('Phân tích theo quyền của đơn')
      await click('Đối chiếu hồ sơ đã nộp')
      const report=page.locator('.match-report')
      await expect(report).toBeVisible({timeout:40000})
      if(process.env.HM_EXPECT_EMBEDDINGS)await expect(report).toContainText('MiniLM')
      await expect(report).toContainText('Docker Compose')
      await expect(report).toContainText('Spring Boot · Có mô tả sử dụng')
      await expect(report).toContainText('PostgreSQL · Có mô tả sử dụng')
      await expect(report).toContainText('Java · Có đề cập')
      await expect(report).toContainText('Chưa đọc đầu trang và chân trang DOCX')
      await expect(report.locator('article').filter({hasText:'Kafka'})).toContainText('Chưa thể kiểm tra')
      const compose=report.locator('article').filter({hasText:'Docker Compose'})
      await compose.getByText(/Xem bằng chứng · Đoạn/).click()
      await expect(compose.locator('blockquote')).toContainText('Dùng Docker Compose')
      await capture('company-match')
      const task=(await (await page.request.get('/api/v1/matches?application='+appId)).json())[0].id
      await use(candidate)
      await page.goto(link)
      await click('Thu hồi quyền phân tích')
      await expect(page.getByText('Không cho phép phân tích bằng AI.')).toBeVisible()
      await use(owner)
      expect((await page.request.get('/api/v1/matches/'+task)).status()).toBe(404)
      await use(candidate)
    } else {
      const cv=(await resumes())[0]
      expect((await page.request.post(cvPath,{headers,multipart:{resume:cv.id,rev:cv.rev,
        file:{name:'next.docx',mimeType:'application/vnd.openxmlformats-officedocument.wordprocessingml.document',buffer:readFileSync(docx)}}})).ok()).toBeTruthy()
      const latest=(await resumes())[0]
      expect(latest.version_no).toBe(3)
      expect((await page.request.post(cvPath+'/change',{headers,data:{id:cv.id,rev:latest.rev,action:'archive'}})).ok()).toBeTruthy()
      expect((await page.request.get(cvPath+'/'+cv.version+'/file')).status()).toBe(404)
    }
    await use(admin)
    expect((await page.request.get(receipt)).status()).toBe(403)
    await use(owner)
    await page.goto('/applications/?job='+jobId)
    await click('Bảng Kanban')
    await capture('kanban')
    await page.getByRole('link',{name:new RegExp(tag)}).click()
    await expect(page.getByText('Tôi quan tâm đến vị trí Backend.')).toBeVisible()
    await expect(page.getByText('Không cho phép phân tích bằng AI.')).toBeVisible()
    const contents=await page.request.get(receipt+'/preview')
    expect(contents.status()).toBe(200)
    async function interview(id:string){
      const link='/applications/?id='+id
      const times=await page.evaluate(()=>{
        const d=new Date()
        const month=d.getMonth()
        d.setDate(d.getDate()+4)
        d.setHours(10,0,0,0)
        const local=()=>new Date(d.getTime()-60000*d.getTimezoneOffset()).toISOString().slice(0,16)
        const first=local()
        d.setHours(14)
        return {first,second:local(),next:d.getMonth()!==month}
      })
      await page.getByText('Tạo vòng và mời phỏng vấn').click()
      await fill('Tên vòng','Trao đổi '+tag)
      await fill('Giờ bắt đầu',times.first)
      await fill('Liên kết phòng họp','https://example.test/meet')
      await click('Gửi lời mời')
      await expect(page.locator('.meeting-slot')).toContainText('Chờ xác nhận')
      await use(candidate)
      await page.goto('/applications/?calendar=1')
      await page.getByText('Nhắc lịch trên trang').click()
      await page.getByLabel('Trước 24 giờ').uncheck()
      const saved=page.waitForResponse(r=>r.url().endsWith('/calendar/reminders') && r.request().method()==='POST')
      const reloaded=page.waitForEvent('domcontentloaded')
      await click('Lưu tùy chọn')
      expect((await saved).status()).toBe(204)
      await reloaded
      await page.getByText('Nhắc lịch trên trang').click()
      await expect(page.getByLabel('Trước 24 giờ')).not.toBeChecked()
      await expect(page.getByLabel('Trước 1 giờ')).toBeChecked()
      await page.getByText('Nhắc lịch trên trang').click()
      if(times.next)await page.getByRole('button',{name:'Tháng sau'}).click()
      const appointment=page.getByRole('link',{name:new RegExp('Trao đổi '+tag)})
      await expect(appointment).toBeVisible()
      await capture('calendar')
      await appointment.click()
      const original=page.url()
      await click('Xác nhận lịch')
      await page.getByText('Đề nghị đổi giờ',{exact:true}).click()
      // Advance just this fixture's reminder, leaving the interview itself in the future.
      const slot=new URL(original).searchParams.get('slot')!
      expect(slot).toMatch(/^[a-f0-9-]{36}$/)
      sql(`UPDATE interview_reminders SET due_at=now() WHERE slot_id='${slot}' AND hours_before=1;`)
      const upcoming=async()=>(await (await page.request.get('/api/v1/notifications')).json()).items
        .filter((n:{slot_id:string})=>n.slot_id===slot)
      await expect.poll(async()=>(await upcoming()).length,{timeout:10000}).toBe(1)
      await expect.poll(()=>sql(`SELECT count(*) FROM notifications WHERE slot_id='${slot}' AND mail_state='SENT';`),
        {timeout:15000}).toBe('2')
      await fill('Giờ đề xuất',times.second)
      await fill('Lý do đổi giờ','Trùng giờ học')
      await click('Gửi đề nghị đổi giờ')
      await expect(page.locator('.proposal')).toContainText('Chờ bên còn lại')
      expect(await upcoming()).toHaveLength(0)
      await use(owner)
      expect(await upcoming()).toHaveLength(0)
      await page.goto(link)
      await expect(page.locator('.proposal')).toContainText('Trùng giờ học')
      await capture('reschedule')
      await click('Đồng ý giờ mới')
      await expect(page.locator('.meeting-slot').first()).toContainText('Lịch v2')
      await use(candidate)
      await page.goto(original)
      await expect(page.getByRole('alert')).toContainText('phiên bản cũ')
      await expect(page.locator('.meeting-slot').first()).toContainText('14:00')
      await expect(page.getByRole('button',{name:'Xác nhận lịch'})).toHaveCount(0)
      await use(owner)
      await page.goto(link)
    }
    async function sendOffer(id:string) {
      const link='/applications/?id='+id
      const endpoint='/api/v1/applications/'+id
      await page.getByText('Tạo đề nghị nhận việc',{exact:true}).click()
      await fill('Vị trí nhận việc','Kỹ sư '+tag)
      await fill('Nơi làm việc','Hà Nội')
      await fill('Lương và quyền lợi','10 triệu VND gross/tháng')
      await fill('Điều kiện nhận việc','Toàn thời gian')
      await fill('Ngày bắt đầu làm',new Date(Date.now()+14*86400000).toISOString().slice(0,10))
      await fill('Hạn nhận lời',new Date(Date.now()+4*86400000).toISOString().slice(0,16))
      const bytes=readFileSync(pdf)
      await page.getByLabel('Thư mời PDF hoặc DOCX').setInputFiles({name:'offer.pdf',mimeType:'application/pdf',buffer:bytes})
      await click('Lưu và xem trước')
      await expect(page.locator('.offer-body')).toContainText('Bản nháp')
      await capture('offer-draft')
      const draft=(await (await page.request.get(endpoint)).json()).offers[0]
      const path=endpoint+'/offers/'+draft.id+'/letter'
      expect((await (await page.request.get(path)).body()).equals(bytes)).toBeTruthy()
      await use(candidate)
      expect((await (await page.request.get(endpoint)).json()).offers).toEqual([])
      expect((await page.request.get(path)).status()).toBe(404)
      await use(owner)
      await click('Gửi đề nghị')
      await expect(page.locator('.offer-body')).toContainText('Đang chờ phản hồi')
      await use(candidate)
      await page.goto(link)
      await expect(page.getByRole('button',{name:'Chấp nhận đề nghị'})).toBeVisible()
      await capture('offer')
      expect((await (await page.request.get(path)).body()).equals(bytes)).toBeTruthy()
      await page.goto('/applications/?notifications=1')
      await expect(page.getByText('Đang cập nhật trực tiếp')).toBeVisible()
      const notice=page.locator('.inbox article').filter({hasText:'Đã gửi đề nghị nhận việc'})
      await expect(notice).toHaveCount(1,{timeout:12000})
      const mailbox=process.env.HM_MAIL_URL??'http://127.0.0.1:8025'
      const offerMails=async()=>{
        const response=await page.request.get(mailbox+'/api/v1/search',{params:{query:'to:'+candidate+'@example.test'}})
        return (await response.json()).messages.filter((m:{Subject:string})=>m.Subject.includes('Đã gửi đề nghị nhận việc')).length
      }
      await expect.poll(offerMails,{timeout:15000}).toBe(1)
      sql(`UPDATE outbox_deliveries d SET state='PENDING',next_run_at=now()
        FROM outbox_events e WHERE d.event_id=e.id AND e.aggregate_id='${id}' AND e.event_type='OfferSent'
          AND d.consumer='Notification' AND d.state='SUCCESS';`)
      await expect.poll(()=>sql(`SELECT d.state FROM outbox_deliveries d JOIN outbox_events e ON e.id=d.event_id
        WHERE e.aggregate_id='${id}' AND e.event_type='OfferSent' AND d.consumer='Notification';`)).toBe('SUCCESS')
      expect(sql(`SELECT count(*) FROM notifications WHERE application_id='${id}' AND event_type='OfferSent'
        AND user_id='${candidate}';`)).toBe('1')
      expect(await offerMails()).toBe(1)
      await capture('inbox')
      const inbox='/api/v1/notifications'
      const offerNotice=(await (await page.request.get(inbox)).json()).items.find((n:{label:string})=>n.label==='Đã gửi đề nghị nhận việc')
      expect(offerNotice.application_id).toBe(id)
      await expect(notice.getByRole('button',{name:'Đánh dấu đã đọc'})).toBeVisible()
      expect((await page.request.post(inbox+'/read',{headers,data:{id:offerNotice.id}})).ok()).toBeTruthy()
      await expect(notice.getByRole('button',{name:'Đánh dấu đã đọc'})).toHaveCount(0,{timeout:10000})
      await click('Đọc tất cả')
      await expect(page.getByText('0 chưa đọc',{exact:true})).toBeVisible()
      await page.getByLabel('Nhận email sự kiện tuyển dụng').click()
      await expect.poll(async()=>(await (await page.request.get(inbox)).json()).email).toBe(false)
      await notice.getByRole('link',{name:'Mở đơn'}).click()
      await expect(page.getByRole('button',{name:'Chấp nhận đề nghị'})).toBeVisible()
      await use(owner)
      await page.goto('/applications/?notifications=1')
      await expect(page.getByLabel('Nhận email sự kiện tuyển dụng')).toBeChecked()
      await expect(notice).toHaveCount(1)
      await notice.getByRole('button',{name:'Đánh dấu đã đọc'}).click()
      await expect(notice.getByRole('button',{name:'Đánh dấu đã đọc'})).toHaveCount(0)
      await notice.getByRole('link',{name:'Mở đơn'}).click()
      await expect(page.getByText('Thu hồi đề nghị',{exact:true})).toBeVisible()
      if(mobile){
        await page.getByText('Thu hồi đề nghị',{exact:true}).click()
        await fill('Lý do gửi bên còn lại','Đổi thời gian bắt đầu')
        await click('Xác nhận · Thu hồi đề nghị')
        await expect(page.locator('.offer-body')).toContainText('Đã thu hồi')
      }else{
        await use(candidate)
        await page.goto(link)
        await click('Chấp nhận đề nghị')
        await expect(page.locator('.offer-body')).toContainText('Đã nhận lời')
        await page.getByText('Yêu cầu hủy sau nhận lời',{exact:true}).click()
        await fill('Lý do gửi bên còn lại','Thay đổi kế hoạch')
        await click('Xác nhận · Yêu cầu hủy sau nhận lời')
        await expect(page.getByRole('button',{name:'Rút yêu cầu hủy'})).toBeVisible()
        await use(owner)
        await page.goto(link)
        await expect(page.getByRole('button',{name:'Xác nhận đã tuyển'})).toHaveCount(0)
        await click('Đồng ý hủy')
        await expect(page.getByRole('heading',{name:'Đơn đã kết thúc'})).toBeVisible()
        await expect(page.getByText(/^Đã hủy sau nhận lời · /)).toBeVisible()
        expect((await page.request.get(path)).status()).toBe(404)
        expect((await page.request.get(endpoint+'/preview')).status()).toBe(404)
      }
      return path
    }
    async function supplement(id:string){
      const link='/applications/?id='+id
      await page.getByText('Yêu cầu bổ sung tài liệu',{exact:true}).click()
      await fill('Loại tài liệu','Chứng nhận')
      await fill('Mục đích','Xác nhận kỹ năng')
      await fill('Hạn bổ sung',new Date(Date.now()+2*86400000).toISOString().slice(0,16))
      await click('Gửi yêu cầu')
      await expect(page.getByText('Đang chờ',{exact:true})).toBeVisible()
      await use(candidate)
      await page.goto(link)
      await page.getByLabel('Tài liệu PDF hoặc DOCX').setInputFiles(docx)
      await click('Gửi tài liệu')
      await expect(page.getByText('Đã gửi',{exact:true})).toBeVisible()
      await use(owner)
      await page.goto(link)
      await page.getByRole('button',{name:/^Xem .*docx/}).click()
      await expect(page.frameLocator('iframe').locator('body')).toContainText('Docker Compose')
      return (await page.locator('iframe').getAttribute('src'))!
    }
    if(mobile) {
      expect(await contents.text()).toContain('Docker Compose')
      await click('Bắt đầu xem xét')
      await expect(page.getByRole('button',{name:'Chọn qua hồ sơ'})).toBeVisible()
      await fill('Ghi chú nội bộ','Riêng của nhóm')
      await click('Lưu ghi chú')
      await expect(page.getByText(/Riêng của nhóm/)).toBeVisible()
      const file=await supplement(appId!)
      await click('Chọn qua hồ sơ')
      await expect(page.getByText('Qua hồ sơ',{exact:true})).toBeVisible()
      await interview(appId!)
      await click('Hủy buổi phỏng vấn')
      const letter=await sendOffer(appId!)
      await page.getByText('Từ chối hồ sơ',{exact:true}).click()
      await page.getByLabel('Lý do nội bộ').selectOption('OTHER')
      await fill('Diễn giải riêng','Lý do kín')
      await fill('Lời nhắn ứng viên','Cảm ơn bạn đã ứng tuyển.')
      await capture('reject')
      await click('Xác nhận từ chối')
      await expect(page.getByRole('heading',{name:'Đơn đã kết thúc'})).toBeVisible()
      await expect(page.getByText(/Đã từ chối/)).toBeVisible()
      expect((await page.request.get(receipt)).status()).toBe(404)
      expect((await page.request.get(letter)).status()).toBe(404)
      expect((await page.request.get(file)).status()).toBe(404)
      await use(candidate)
      await page.goto('/applications/?id='+appId)
      await expect(page.getByText(/Cảm ơn bạn đã ứng tuyển/)).toBeVisible()
      expect(await (await page.request.get(receipt)).text()).not.toMatch(/Riêng của nhóm|Lý do kín|OTHER/)
      return
    }
    expect((await contents.body()).equals(readFileSync(pdf))).toBeTruthy()
    expect((await page.request.get(cvPath+'/'+snapshot.resume_version_id+'/analysis')).status()).toBe(403)
    await use(owner)
    await page.goto(detail)
    await page.getByRole('link',{name:'Sửa tin'}).click()
    await fill('Tiêu đề tin','Hạ tầng '+tag)
    await click('Tiếp theo')
    await fill('Trần lương (VND)','12000000')
    await click('Tiếp theo')
    await page.getByRole('textbox',{name:/Mô tả công việc/}).fill('Phát triển ứng dụng cho hệ thống bán lẻ. Từ 1 năm kinh nghiệm.')
    await click('6. Xem trước')
    await expect(page.getByText('Điều kiện kinh nghiệm có thể mâu thuẫn')).toBeVisible()
    await click('Xác nhận và gửi duyệt')
    await expect(page.getByText('v2 · Chờ duyệt',{exact:true}).first()).toBeVisible()
    expect((await (await page.request.get(path)).json()).title).toBe(title)
    await use(admin)
    await page.goto(detail)
    await expect(page.getByText('Điều kiện kinh nghiệm có thể mâu thuẫn')).toBeVisible()
    await click('So sánh với bản công bố')
    await expect(page.getByRole('heading',{name:title})).toBeVisible()
    await click('Duyệt công bố')
    await expect(page.getByText('v2 · Đã duyệt',{exact:true})).toBeVisible()
    const find=async(q:string)=>(await (await page.request.get('/api/v1/jobs',{params:{q:q+' '+tag}})).json()).items
    expect(await find('nen tang')).toHaveLength(0)
    expect(await find('ha tang')).toHaveLength(1)
    await use(candidate)
    await page.goto('/applications/?id='+appId)
    await expect(page.getByText('Đề xuất · v2')).toBeVisible()
    await capture('terms')
    await click('Đồng ý điều kiện mới')
    await expect(page.getByText('Điều kiện đã đồng ý · JD v2')).toBeVisible()
    await page.getByRole('link',{name:'Thay CV'}).click()
    await click('Chọn CV thay thế')
    await fill('Tên CV','Hồ sơ thay thế')
    await page.getByLabel('Tệp PDF hoặc DOCX').setInputFiles(docx)
    await click('Lưu và chọn CV')
    await click('Xem trước hồ sơ')
    await page.getByLabel(/Tôi xác nhận gửi/).check()
    await click('Xác nhận thay CV')
    await expect(page.getByRole('link',{name:'Lần nộp trước'})).toBeVisible()
    const replaced=page.url()
    await use(owner)
    expect((await page.request.get(receipt+'/preview')).status()).toBe(404)
    await page.goto(replaced)
    const file=await supplement(new URL(replaced).searchParams.get('id')!)
    await click('Bắt đầu xem xét')
    await click('Chọn qua hồ sơ')
    await interview(new URL(replaced).searchParams.get('id')!)
    await use(candidate)
    await page.goto(replaced)
    await click('Rút đơn')
    await page.getByRole('link',{name:'Nộp lại'}).click()
    // Leave page two without extractable content while preserving PDF byte offsets.
    const partial=Buffer.from(readFileSync(pdf).toString('latin1').replace('/Contents 8 0 R','/Contents null '),'latin1')
    const uploaded=await page.request.post(cvPath,{headers,multipart:{name:'Hồ sơ cần kiểm tra',
      file:{name:'partial.pdf',mimeType:'application/pdf',buffer:partial}}})
    expect(uploaded.ok()).toBeTruthy()
    const partialVersion=(await uploaded.json()).version
    await click('Đối chiếu CV với JD')
    await page.getByLabel('CV để đối chiếu').selectOption(partialVersion)
    await click('Đồng ý và đọc CV')
    await expect(page.getByRole('button',{name:'Cho phép và đối chiếu'})).toBeVisible({timeout:15000})
    await click('Cho phép và đối chiếu')
    await expect(page.locator('.match-report')).toContainText('Trang 2 · không có văn bản đọc được',{timeout:30000})
    await expect(page.locator('.match-report')).toContainText('Spring Boot · Chưa thể kiểm tra')
    await click('Đóng đối chiếu')
    await click('Ứng tuyển')
    await page.getByLabel('Phiên bản CV').selectOption(partialVersion)
    await click('Xem trước hồ sơ')
    await page.getByLabel(/Tôi xác nhận gửi/).check()
    await click('Xác nhận nộp lại')
    await expect(page.getByText('Đã nộp',{exact:true})).toBeVisible()
    expect(page.url()).not.toBe(replaced)
    const newReceipt='/api/v1/applications/'+new URL(page.url()).searchParams.get('id')
    await use(owner)
    expect((await (await page.request.get(newReceipt+'/preview')).body()).equals(partial)).toBeTruthy()
    expect((await page.request.get(file)).status()).toBe(404)
    await page.reload()
    await click('Bắt đầu xem xét')
    await click('Chọn qua hồ sơ')
    await sendOffer(newReceipt.split('/').at(-1)!)
    await page.goto(detail)
    await click('Đóng tin')
    await expect(page.getByText('Đã đóng',{exact:true})).toBeVisible()
    await use(candidate)
    expect((await (await page.request.get(receipt)).json()).submitted_version_id).toBe(snapshot.submitted_version_id)
    expect(await find('ha tang')).toHaveLength(0)
    expect((await page.request.get(path)).status()).toBe(404)
  } finally {
    const keys=sql(`SELECT object_key FROM files WHERE owner_id='${candidate}' OR (owner_id='${owner}' AND purpose='OFFER');`).split(/\r?\n/).filter(Boolean)
    if(keys.length && keys.every(k=>/^(resumes|avatars|supplements|offers)\/[a-f0-9-]{36}$/.test(k))) {
      execFileSync('docker',['compose','exec','-T','minio','sh','-ec',
        'mc alias set fixture http://localhost:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >/dev/null; for key do mc rm "fixture/hiremind-private/$key"; done',
        'cleanup',...keys])
    }
    sql(`BEGIN;
      CREATE TEMP TABLE fixture AS SELECT id FROM jobs WHERE company_id='${company}';
      CREATE TEMP TABLE submitted AS SELECT id FROM applications WHERE job_id IN (SELECT id FROM fixture);
      CREATE TEMP TABLE grants AS SELECT id FROM consent_grants WHERE candidate_id IN (SELECT id FROM candidates WHERE user_id='${candidate}');
      CREATE TEMP TABLE envelopes AS SELECT id FROM outbox_events WHERE aggregate_id IN (SELECT id FROM submitted UNION SELECT id FROM grants);
      DELETE FROM outbox_deliveries WHERE event_id IN (SELECT id FROM envelopes);
      DELETE FROM outbox_events WHERE id IN (SELECT id FROM envelopes);
      DELETE FROM audit_entries WHERE resource_type='application' AND resource_id IN (SELECT id FROM submitted);
      DELETE FROM file_access_log WHERE application_id IN (SELECT id FROM submitted) OR actor_id='${candidate}';
      DELETE FROM skill_evidence WHERE candidate_skill_id IN (
          SELECT s.id FROM candidate_skills s JOIN candidates c ON c.id=s.candidate_id WHERE c.user_id='${candidate}');
      DELETE FROM candidate_skills WHERE candidate_id IN (SELECT id FROM candidates WHERE user_id='${candidate}');
      DELETE FROM career_goals WHERE candidate_id IN (SELECT id FROM candidates WHERE user_id='${candidate}');
      DELETE FROM source_chunks WHERE task_id IN (SELECT id FROM ai_tasks WHERE actor_id='${candidate}');
      DELETE FROM resume_parse_runs WHERE task_id IN (SELECT id FROM ai_tasks WHERE actor_id='${candidate}');
      DELETE FROM ai_tasks WHERE actor_id IN ('${candidate}','${owner}');
      DELETE FROM consent_events WHERE candidate_id IN (SELECT id FROM candidates WHERE user_id='${candidate}');
      DELETE FROM consent_grants WHERE id IN (SELECT id FROM grants);
      DELETE FROM command_receipts WHERE application_id IN (SELECT id FROM submitted);
      DELETE FROM document_attachments WHERE request_id IN (SELECT id FROM document_requests WHERE application_id IN (SELECT id FROM submitted));
      DELETE FROM document_requests WHERE application_id IN (SELECT id FROM submitted);
      DELETE FROM job_change_acknowledgements WHERE application_id IN (SELECT id FROM submitted);
      DELETE FROM application_notes WHERE application_id IN (SELECT id FROM submitted);
      DELETE FROM application_history WHERE application_id IN (SELECT id FROM submitted);
      DELETE FROM application_snapshots WHERE application_id IN (SELECT id FROM submitted);
      DELETE FROM applications WHERE id IN (SELECT id FROM submitted);
      DELETE FROM resume_versions WHERE candidate_id IN (SELECT id FROM candidates WHERE user_id='${candidate}');
      DELETE FROM resumes WHERE candidate_id IN (SELECT id FROM candidates WHERE user_id='${candidate}');
      DELETE FROM candidates WHERE user_id='${candidate}';
      DELETE FROM files WHERE owner_id='${candidate}';
      DELETE FROM files WHERE owner_id='${owner}' AND purpose='OFFER';
      DELETE FROM job_search_documents WHERE job_id IN (SELECT id FROM fixture);
      DELETE FROM job_drafts WHERE job_id IN (SELECT id FROM fixture);
      DELETE FROM job_events WHERE job_id IN (SELECT id FROM fixture);
      DELETE FROM job_reviews WHERE job_id IN (SELECT id FROM fixture);
      UPDATE jobs SET state='CLOSED',current_version_id=NULL WHERE id IN (SELECT id FROM fixture);
      ${['job_salaries','requirements','job_locations'].map(table=>'DELETE FROM '+table+' WHERE job_version_id IN (SELECT id FROM job_versions WHERE job_id IN (SELECT id FROM fixture));').join('\n')}
      DELETE FROM job_versions WHERE job_id IN (SELECT id FROM fixture);
      DELETE FROM jobs WHERE id IN (SELECT id FROM fixture);
      DELETE FROM memberships WHERE company_id='${company}';
      DELETE FROM companies WHERE id='${company}';
      DELETE FROM recruiter_profiles WHERE user_id='${owner}';
      DELETE FROM admin_permissions WHERE user_id='${admin}';
      DELETE FROM sessions WHERE user_id IN ('${admin}','${owner}','${candidate}');
      DELETE FROM user_roles WHERE user_id IN ('${admin}','${owner}','${candidate}');
      DELETE FROM users WHERE id IN ('${admin}','${owner}','${candidate}');
      COMMIT;`)
  }
})
