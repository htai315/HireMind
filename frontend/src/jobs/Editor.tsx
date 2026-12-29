import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowRight, Check, Save } from 'lucide-react'
import { api, basis, empty, employment, frequency, kind, level, local, mode, period, type Draft, type Item } from './model'
import { Description, Options } from './JobContent'
import { ExperienceCheck } from './ExperienceCheck'

const steps=['Thông tin','Lương và nơi làm','Mô tả','Yêu cầu','Phúc lợi','Xem trước']
export function Editor({item,initial,copy}:{item?:Item;initial?:Draft;copy?:boolean}) {
  const [d,set]=useState<Draft>(()=>{
    const data={...empty}
    if(initial) for (const k of Object.keys(empty) as (keyof Draft)[]) Object.assign(data,{[k]:initial[k]})
    if(copy)data.proposed_end=null
    return data
  })
  const [record,setRecord]=useState({id:copy?undefined:item?.id,rev:copy?undefined:item?.rev})
  const [dirty,change]=useState(false)
  const [busy,working]=useState(false)
  const [error,fail]=useState('')
  const [note,say]=useState('')
  const [step,go]=useState(0)
  const locked=!copy && !!item?.current_version_id
  const update=(patch:Partial<Draft>)=>{set({...d,...patch});change(true);say('');fail('')}
  async function save(submit:boolean) {
    working(true);change(false);fail('');say('')
    try {
      const result=await api<{id:string}>('/manage',{id:record.id,expectedRev:record.rev,action:submit?'submit':'save',
        source:copy?item?.id:undefined,draft:d})
      if(submit){location.replace('?id='+result.id);return}
      setRecord({id:result.id,rev:(record.rev??1)+1})
      history.replaceState(null,'','?id='+result.id+'&edit=1')
      say('Đã lưu nháp')
    } catch(e){fail((e as Error).message)}
    finally {working(false)}
  }
  useEffect(()=>{
    if(!dirty || busy || error)return
    const timer=setTimeout(()=>void save(false),2200)
    return ()=>clearTimeout(timer)
  },[dirty,busy,d,error])
  const text=(key:keyof Draft,title:string,placeholder='',rows=0,max=160)=>{
    const attrs={value:String(d[key]??''),placeholder,maxLength:max,disabled:key==='position' && locked}
    return <label>{title}{rows?<textarea {...attrs} rows={rows} onChange={e=>update({[key]:e.target.value})}/>:
      <input {...attrs} onChange={e=>update({[key]:e.target.value})}/>}</label>
  }
  const select=(key:keyof Draft,title:string,values:Record<string,string>)=><label>{title}
    <select value={String(d[key]??'')} onChange={e=>{
      const v=e.target.value
      if(key==='kind')update({kind:v,floor_vnd:null,ceiling_vnd:null})
      else if(key==='work_mode')update({work_mode:v,onsite_frequency:v==='REMOTE'?'NONE':v==='HYBRID'?'WEEKLY':'DAILY'})
      else update({[key]:v||null})
    }}><Options values={values}/></select></label>
  const number=(key:'headcount'|'floor_vnd'|'ceiling_vnd',title:string)=><label>{title}
    <input type="number" min="1" max={key==='headcount'?10000:9999999999999} value={d[key]??''}
      onChange={e=>update({[key]:e.target.value?Number(e.target.value):null})}/></label>
  return <section className="detail">
    <a href={record.id?'?id='+record.id:'/jobs/manage/'}><ArrowLeft/>Quay lại</a>
    <h1>{copy?'Sao chép tin':item?'Chỉnh sửa JD':'Tạo tin tuyển dụng'}</h1>
    <nav className="steps">{steps.map((s,i)=><button key={s} aria-current={step===i?'step':undefined} onClick={()=>go(i)}>{i+1}. {s}</button>)}</nav>
    <div className="panel">
      {step===0 && <>
        {text('title','Tiêu đề tin','Kỹ sư Backend Java')}
        <div className="pair">{text('position','Vị trí','Backend')}{select('level','Cấp bậc',level)}
          {select('employment','Loại việc',employment)}{number('headcount','Số lượng tuyển')}
          {text('experience','Kinh nghiệm','Ví dụ từ 1 năm')}
          <label>Hạn nhận hồ sơ<input type="datetime-local" disabled={locked} value={local(locked?item?.closes_at??null:d.proposed_end)}
            onChange={e=>update({proposed_end:e.target.value?new Date(e.target.value).toISOString():null})}/></label></div>
        {locked && <p>Đổi vị trí cần tạo tin mới. Dùng yêu cầu gia hạn để thay đổi hạn nhận.</p>}
      </>}
      {step===1 && <>
        <div className="pair">{select('kind','Công bố lương',kind)}{select('period','Chu kỳ',period)}
          {select('basis','Cơ sở lương',{'':'Chưa xác định',...basis})}
          {['RANGE','FIXED','MINIMUM'].includes(d.kind) && number('floor_vnd',d.kind==='FIXED'?'Mức lương (VND)':'Sàn lương (VND)')}
          {['RANGE','MAXIMUM'].includes(d.kind) && number('ceiling_vnd','Trần lương (VND)')}</div>
        <h2>Nơi làm việc</h2>
        <div className="pair">{select('work_mode','Hình thức',mode)}{select('onsite_frequency','Đến văn phòng',frequency)}
          {text('office','Địa điểm văn phòng','Hà Nội, Đà Nẵng',0,500)}
          {text('allowed','Khu vực làm từ xa','Việt Nam',0,500)}
          {text('timezone','Múi giờ')}</div>
        <small>Ngăn cách nhiều địa điểm bằng dấu phẩy.</small>
        <label className="check"><input type="checkbox" checked={d.relocation} onChange={e=>update({relocation:e.target.checked})}/>Cần chuyển nơi ở</label>
        <label className="check"><input type="checkbox" checked={d.flexible} onChange={e=>update({flexible:e.target.checked})}/>Linh hoạt giờ làm</label>
      </>}
      {step===2 && text('description','Mô tả công việc','Nhiệm vụ, sản phẩm và công nghệ',9,5000)}
      {step===3 && <>
        <p>Viết mỗi yêu cầu trên một dòng. Dùng <b>Java | Kotlin</b> nếu chỉ cần một trong hai. Dùng <b>2: SQL | Git | Docker</b> nếu cần ít nhất hai.</p>
        {text('mandatory','Yêu cầu bắt buộc','',6,2000)}{text('preferred','Ưu tiên','',4,2000)}
      </>}
      {step===4 && <>{text('benefits','Phúc lợi','',5,1000)}{text('process','Quy trình dự kiến','',5,1000)}</>}
      {step===5 && <><ExperienceCheck draft={d}/><Description d={d} end={locked?item?.closes_at:null}/>
        <p>Khi gửi duyệt, bạn xác nhận các điều kiện trên. Bản này sẽ được khóa. Tin đang tuyển giữ nguyên nội dung đến khi bản mới được duyệt.</p></>}
      {error && <p role="alert">{error}</p>}
      <div className="spread actions"><span role="status">{busy?'Đang lưu…':dirty?'Chưa lưu':note}</span>
        <div className="row">
          <button disabled={busy} onClick={()=>void save(false)}><Save/>Lưu nháp</button>
          {step>0 && <button onClick={()=>go(step-1)}>Trước</button>}
          {step<5?<button className="primary" onClick={()=>go(step+1)}>Tiếp theo<ArrowRight/></button>:
            <button disabled={busy} className="primary" onClick={()=>void save(true)}><Check/>Xác nhận và gửi duyệt</button>}
        </div></div>
    </div>
  </section>
}
