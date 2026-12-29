import { useEffect, useState } from 'react'
import { Bell, CheckCheck } from 'lucide-react'
import { date } from '../jobs/model'
import './inbox.css'

type Notice={id:number;application_id:string;label:string;closed:boolean;created_at:string;read_at?:string;slot_id?:string;hours_before?:number}
type Data={items:Notice[];latest:number;unread:number;role:string;email:boolean;more:boolean}
const root='/api/v1/notifications'

export function Inbox(){
  const [data,show]=useState<Data>()
  const [error,fail]=useState('')
  const [before,page]=useState(0)
  const [revision,refresh]=useState(0)
  const [live,connect]=useState(false)
  const [busy,wait]=useState(false)
  useEffect(()=>{
    let active:AbortController|undefined
    let events:EventSource|undefined
    function load(){
      active?.abort()
      const c=new AbortController()
      active=c
      void fetch(root+'?before='+before,{signal:c.signal}).then(async r=>{
        if(!r.ok)throw new Error('Hãy đăng nhập và chọn vai trò để xem thông báo.')
        const result:Data=await r.json()
        if(!c.signal.aborted){show(result);fail('')}
      }).catch(e=>{if(!c.signal.aborted){show(undefined);fail(e.message);events?.close();connect(false)}})
    }
    function stop(){active?.abort();events?.close()}
    function start(){
      stop();connect(false)
      if(document.hidden){show(undefined);return}
      load()
      events=new EventSource(root+'/stream')
      events.addEventListener('refresh',()=>{connect(true);load()})
      events.addEventListener('session',()=>{stop();show(undefined);connect(false);fail('Phiên đã thay đổi. Hãy tải lại hộp thư.')})
      events.onerror=()=>{connect(false);load()}
    }
    start()
    document.addEventListener('visibilitychange',start)
    return ()=>{stop();document.removeEventListener('visibilitychange',start)}
  },[before,revision])
  async function change(path:string,body:object,go?:string){
    if(busy)return
    wait(true)
    try{
      const res=await fetch(root+path,{method:'POST',headers:{'Content-Type':'application/json','X-HM-Request':'1'},body:JSON.stringify(body)})
      if(!res.ok)throw new Error('Không thể cập nhật hộp thư. Vui lòng thử lại.')
      if(go)location.assign(go)
      else refresh(n=>n+1)
    }catch(e){fail((e as Error).message)}
    finally{wait(false)}
  }
  return <section className="detail inbox">
    <a href="/applications/">← Danh sách đơn</a>
    <div className="spread"><h1>Thông báo</h1><small>{live?'Đang cập nhật trực tiếp':'Đang kết nối…'}</small></div>
    {error && <p role="alert">{error} <button onClick={()=>refresh(n=>n+1)}>Thử lại</button></p>}
    {data && <>
      <div className="panel">
        <div className="spread">
          <strong role="status"><Bell/> {data.unread} chưa đọc</strong>
          <button disabled={busy||!data.unread} onClick={()=>void change('/read',{through:data.latest})}>
            <CheckCheck/>Đọc tất cả</button>
        </div>
        <label className="check"><input type="checkbox" disabled={busy} checked={data.email}
          onChange={e=>void change('/settings',{email:e.target.checked})}/>Nhận email sự kiện tuyển dụng</label>
        <small>Áp dụng cho vai trò {data.role==='CANDIDATE'?'ứng viên':'nhà tuyển dụng'}. <a href="?calendar=1">Tùy chỉnh nhắc lịch</a></small>
      </div>
      {data.items.length===0 && <p>Chưa có thông báo.</p>}
      {data.items.map(n=>{
        const closed=n.closed && data.role==='RECRUITER'
        const url=closed?'?closed=1':'?id='+n.application_id+(n.slot_id?'&slot='+n.slot_id:'')
        return <article className={'panel '+(n.read_at?'':'unread')} key={n.id}>
          <div className="spread"><b>{n.label}{n.hours_before?' · Trước '+n.hours_before+' giờ':''}</b><small>{date(n.created_at)}</small></div>
          <small>Mã đơn {n.application_id}</small>
          <div className="row">
            <a href={url} onClick={e=>{if(!n.read_at){e.preventDefault();void change('/read',{id:n.id},url)}}}>
              {closed?'Xem đơn đã kết thúc':'Mở đơn'}</a>
            {!n.read_at && <button disabled={busy} onClick={()=>void change('/read',{id:n.id})}>Đánh dấu đã đọc</button>}
          </div>
        </article>
      })}
      <div className="row">
        {before>0 && <button onClick={()=>page(0)}>Mới nhất</button>}
        {data.more && <button onClick={()=>page(data.items.at(-1)!.id)}>Cũ hơn</button>}
      </div>
    </>}
  </section>
}
