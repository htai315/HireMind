import { test, expect, type Page } from '@playwright/test'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'

const mailbox = process.env.HM_MAIL_URL ?? 'http://127.0.0.1:8025'
const origin = process.env.HM_BASE_URL ?? 'http://127.0.0.1:8080'
const auth = '/api/v1/auth/'
const headers = { Origin: origin, 'X-HM-Request': '1' }
const password = 'Demo-only-472958'

function sql(statement: string) {
  // Only generated UUIDs enter these test fixtures. Use the database from this Compose project.
  return execFileSync('docker', ['compose','exec','-T','postgres','sh','-c',
    'exec psql -X -Atq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
    {input:statement,encoding:'utf8'}).trim()
}

async function readLink(page:Page, email:string, purpose:string) {
  let link = ''
  await expect.poll(async()=>{
    const list=await page.request.get(mailbox+'/api/v1/search',{params:{query:'to:'+email}})
    for (const msg of (await list.json()).messages) {
      const mail=await (await page.request.get(mailbox+'/api/v1/message/'+msg.ID)).json()
      const line=mail.Text.split(/\r?\n/).find((s:string)=>s.startsWith(origin+'/account/#'+purpose+'='))
      if (line) { link=line; return true }
    }
    return false
  },{timeout:10000}).toBe(true)
  return link
}

test('S04 verifies mail, isolates roles, rotates sessions and resets credentials once',async({page,browser},info)=>{
  test.setTimeout(75000)
  const email='m102-'+randomUUID()+'@example.test'
  page.setDefaultTimeout(12000)
  const recruiter=info.project.name==='mobile'
  const role=recruiter?'RECRUITER':'CANDIDATE'
  const other=recruiter?'CANDIDATE':'RECRUITER'
  const button=(name:string)=>page.getByRole('button',{name,exact:true}).click()
  const post=(path:string,data:object)=>page.request.post(auth+path,{data,headers})
  const login=async(pwd:string)=>{
    await page.getByLabel('Email',{exact:true}).fill(email.toUpperCase())
    await page.getByLabel('Mật khẩu',{exact:true}).fill(pwd)
    await button('Đăng nhập')
  }
  const old=await browser.newContext({baseURL:origin})
  try {
    await page.goto('/account/')
    await button('Đăng ký')
    await page.getByLabel('Email',{exact:true}).fill(email)
    await button('Gửi email xác minh')
    await expect(page.getByText('Kiểm tra hộp thư')).toBeVisible()
    const signup=await readLink(page,email,'SIGNUP')
    const token=signup.split('=')[1]
    expect((await post('verify',{token,password,displayName:'An',role:'ADMIN'})).status()).toBe(403)
    await page.goto(signup)
    await page.getByLabel('Tên hiển thị').fill('An')
    await page.getByLabel('Vai trò ban đầu').selectOption(role)
    await page.getByLabel('Mật khẩu mới',{exact:true}).fill(password)
    await button('Hoàn tất đăng ký')
    await expect(page.getByRole('status')).toContainText('Email đã xác minh')
    expect((await post('verify',{token,password,displayName:'An',role})).status()).toBe(422)
    await login(password)
    await expect(page.getByText('Không gian của bạn')).toBeVisible()
    expect((await (await page.request.get(auth+'me')).json()).roles).toEqual([role])
    expect((await post('switch',{role:other})).status()).toBe(403)
    expect((await post('switch',{role:'ADMIN'})).status()).toBe(403)
    const cookies=await page.context().cookies()
    expect(cookies.find(c=>c.name==='HM_SESSION')).toMatchObject({httpOnly:true,sameSite:'Lax'})
    await old.addCookies(cookies)
    sql(`INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u,roles r WHERE email='${email}' AND code='${other}';`)
    await page.reload()
    await button(recruiter?'Ứng viên':'Nhà tuyển dụng')
    await expect(page.getByRole('button',{pressed:true})).toContainText(recruiter?'Ứng viên':'Nhà tuyển dụng')
    expect((await old.request.get(auth+'me')).status()).toBe(401)
    await old.addCookies(await page.context().cookies())
    expect((await old.request.get(auth+'me')).status()).toBe(200)
    await button('Đăng xuất')
    await expect(page.getByRole('status')).toContainText('đăng xuất')
    expect((await old.request.get(auth+'me')).status()).toBe(401)
    expect((await old.request.post(auth+'login',{data:{email,password},headers})).status()).toBe(200)
    await button('Quên mật khẩu?')
    await page.getByLabel('Email',{exact:true}).fill(email)
    await button('Gửi liên kết')
    await expect(page.getByText('Kiểm tra hộp thư')).toBeVisible()
    const reset=await readLink(page,email,'RESET')
    await page.goto(reset)
    await page.getByLabel('Mật khẩu mới',{exact:true}).fill(password+'2')
    await button('Đặt mật khẩu mới')
    await expect(page.getByRole('status')).toContainText('Mật khẩu đã đổi')
    expect((await post('reset',{token:reset.split('=')[1],password})).status()).toBe(422)
    expect((await old.request.get(auth+'me')).status()).toBe(401)
    expect((await post('login',{email,password})).status()).toBe(401)
    await login(password+'2')
    await expect(page.getByText('Không gian của bạn')).toBeVisible()
    sql(`UPDATE users SET state='LOCKED',rev=rev+1 WHERE email='${email}'`)
    expect((await page.request.get(auth+'me')).status()).toBe(401)
    expect((await post('login',{email,password:password+'2'})).status()).toBe(401)
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
  } finally {
    await old.close()
    sql(`BEGIN;
      ${['sessions','verification_tokens','auth_identities','user_roles'].map(t=>
        "DELETE FROM "+t+" WHERE user_id=(SELECT id FROM users WHERE email='"+email+"');").join('\n')}
      DELETE FROM users WHERE email='${email}';
      COMMIT;`)
  }
})

test('rejects cross-site mutation, anonymous access and bogus OAuth callbacks',async({request})=>{
  expect((await request.post(auth+'logout',{headers:{Origin:origin},data:{}})).status()).toBe(403)
  const missing='absent-'+randomUUID()+'@example.test'
  expect((await request.post(auth+'forgot',{headers,data:{email:missing}})).status()).toBe(202)
  expect((await request.post(auth+'google/start',{headers,data:{role:'ADMIN'}})).status()).toBe(403)
  expect((await request.post(auth+'google/start',{headers,data:{link:true,password}})).status()).toBe(401)
  expect((await request.post(auth+'register',{data:{email:'test@example.test'},headers:{...headers,Origin:'https://external.invalid'}})).status()).toBe(403)
  expect((await request.get(auth+'me')).status()).toBe(401)
  expect((await request.post(auth+'switch',{headers,data:{role:'ADMIN'}})).status()).toBe(401)
  const response=await request.get(auth+'google/callback?state=invalid&code=invalid',{maxRedirects:0})
  expect(response.headers().location).toBe('/account/?google=failed')
  expect((await request.get(auth+'me')).status()).toBe(401)
})
