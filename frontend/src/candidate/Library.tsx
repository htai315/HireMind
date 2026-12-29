import { useState, type FormEvent } from 'react'
import { MatchPermissions } from '../matching/Match'
import { Check, CloudUpload, Download, Eye, FileText, Plus, ShieldCheck, Star, X } from 'lucide-react'
import { base, request, type Run } from './api'

export type Version = { id:string; name:string; rev:number; version:string; version_no:number; original_name:string
  media_type:string; byte_size:number; created_at:string; ready:boolean; parsing:string; selected:boolean }
type Readout = {chunks:{id:string;section_key:string;page_no:number|null;chunk_no:number;body:string}[]
  issues:string[]; skills:Record<string,string>}
const root=base+'/resumes/'
const labels:Record<string,string>={NOT_STARTED:'Chưa cho phép đọc',QUEUED:'Đang chờ đọc',RUNNING:'Đang đọc',SUCCEEDED:'Đã xử lý',FAILED:'Đọc chưa thành công'}
const consent='Cho phép HireMind đọc nội dung phiên bản này, tách đoạn và gợi ý kỹ năng cho riêng tôi.'
type Props={versions:Version[];run:Run;skills:string[]}

function ConfirmExcerpt({body,run}:{body:string;run:Run}) {
  const [open,setOpen]=useState(false)
  const [kind,setKind]=useState('PROJECT')
  if(!open) return <button className="quiet" onClick={()=>setOpen(true)}>Đưa vào hồ sơ</button>
  return <form onSubmit={e=>{
    e.preventDefault()
    const form=new FormData(e.currentTarget)
    void run(async()=>{
      await request('/entry',{kind,name:form.get('name'),detail:form.get('detail')})
      setOpen(false)
    },'Đã thêm mục tự khai vào hồ sơ.')
  }}>
    <label>Loại mục<select value={kind} onChange={e=>setKind(e.target.value)}>
      <option value="PROJECT">Dự án</option><option value="EDUCATION">Học vấn</option>
      <option value="CERTIFICATE">Chứng chỉ</option><option value="LANGUAGE">Ngoại ngữ</option>
    </select></label>
    <label>Tên mục<input required maxLength={180} name="name"/></label>
    <label>Nội dung xác nhận<textarea defaultValue={body} required maxLength={2000} name="detail"/></label>
    <p>Mục tự khai sẽ được giữ trong hồ sơ kể cả khi thu hồi quyền đọc CV.</p>
    <div className="row"><button>Xác nhận thêm</button>
      <button type="button" onClick={()=>setOpen(false)}>Hủy</button></div>
  </form>
}

function Upload({current,run,close}:{current?:Version;run:Run;close:()=>void}) {
  const [filename,setFilename]=useState('')
  const [name,setName]=useState('')
  const [large,setLarge]=useState(false)
  function submit(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data=new FormData(e.currentTarget)
    if(current){data.set('resume',current.id);data.set('rev',String(current.rev))}
    void run(async()=>{await request('/resumes',data);close()},current?'Đã thêm phiên bản mới.':'Đã thêm CV vào thư viện.')
  }
  return <form className="sheet upload" onSubmit={submit}>
    <div className="spread"><h2>{current?'Thêm phiên bản · '+current.name:'Tải CV lên'}</h2>
      <button type="button" className="quiet" aria-label="Đóng tải lên" onClick={close}><X/></button></div>
    <label className="drop"><CloudUpload/><strong>{filename || 'Chọn tệp hoặc thả CV vào đây'}</strong>
      <span>PDF đến 100 trang hoặc DOCX · Tối đa 10 MB</span>
      <input aria-label="Tệp CV" name="file" type="file" accept=".pdf,.docx" required onChange={e=>{
        const file=e.target.files?.[0]
        setFilename(file?.name??'');setLarge(!!file && file.size>10*1024*1024)
        if(!name && file)setName(file.name.replace(/\.(pdf|docx)$/i,'').slice(0,120))
      }}/>
    </label>
    {large && <p role="alert">Mỗi tệp CV tối đa 10 MB.</p>}
    {!current && <label>Tên CV<input required name="name" placeholder="Ví dụ Java Backend" value={name}
      onChange={e=>setName(e.target.value)} maxLength={120}/></label>}
    <div className="consent"><label className="tick"><input type="checkbox" name="parse" value="true"/>{consent}</label>
      <p>Tùy chọn. Bạn có thể thu hồi quyền để gỡ kết quả đọc và giữ lại tệp gốc.</p></div>
    <button className="primary" disabled={large}><CloudUpload/>Lưu CV</button>
  </form>
}

function VersionRow({v,run,skills}:{v:Version;run:Run;skills:string[]}) {
  const [analysis,setAnalysis]=useState<Readout>()
  const [problem,setProblem]=useState('')
  const [preview,setPreview]=useState(false)
  const file=root+v.version+'/file'
  function change(action:string,message:string){
    void run(()=>request('/resumes/change',{action,id:v.id,rev:v.rev,version:v.version}),message)
  }
  async function result() {
    if (analysis) {setAnalysis(undefined);return}
    setProblem('')
    try {setAnalysis(await request<Readout>('/resumes/'+v.version+'/analysis'))}
    catch(e) {setProblem((e as Error).message)}
  }
  return <div className="version">
    <div className="row"><b className="number">v{v.version_no}</b>
      <strong>{v.original_name}</strong>
      {v.selected && <span className="flag"><Star/>Mặc định</span>}</div>
    <p>{Math.ceil(v.byte_size/1024)} KB · {new Date(v.created_at).toLocaleDateString('vi-VN')} · {v.ready?labels[v.parsing]:'Tệp không khả dụng'}</p>
    {v.ready && <div className="row">
      <button onClick={()=>setPreview(!preview)}><Eye/>{preview?'Ẩn xem trước':'Xem trước'}</button>
      <a className="button" href={file}><Download/>Tải xuống</a>
      <a className="button" href={'/applications/?resume='+v.version}>Đơn dùng bản này</a>
      <button onClick={()=>change(v.selected?'unset':'default',v.selected?'Đã bỏ mặc định.':'Đã đặt phiên bản mặc định.')}>
        <Star/>{v.selected?'Bỏ mặc định':'Đặt mặc định'}</button>
    </div>}
    {preview && v.ready && <>
      {v.media_type!=='application/pdf' && <p>Bản xem dạng văn bản. Tải xuống để xem đầy đủ bố cục DOCX.</p>}
      <iframe title={'Xem trước '+v.original_name} src={file+'?preview=true'}/>
    </>}
    {v.parsing==='NOT_STARTED' ? v.ready && <details><summary>Đọc CV và gợi ý kỹ năng</summary>
      <p>{consent} Tôi có thể thu hồi quyền và gỡ kết quả bất cứ lúc nào.</p>
      <button onClick={()=>change('parse','Đã gửi yêu cầu đọc phiên bản đã chọn.')}><ShieldCheck/>Đồng ý và đọc CV</button>
    </details> : <div className="row">
      {v.parsing==='SUCCEEDED' && <button onClick={result}><FileText/>{analysis?'Ẩn kết quả':'Xem kết quả đọc'}</button>}
      {v.parsing==='FAILED' && <button onClick={()=>change('retry','Đã yêu cầu đọc lại.')}>Thử lại</button>}
      <button className="danger" onClick={()=>{if(confirm('Thu hồi quyền đọc và gỡ kết quả của phiên bản này? Tệp gốc vẫn được giữ.'))
        change('revoke','Đã thu hồi quyền đọc và gỡ kết quả.')}}>Thu hồi quyền đọc</button>
    </div>}
    {problem && <p role="alert">{problem}</p>}
    {analysis && v.parsing==='SUCCEEDED' && <div className="readout">
      {analysis.issues.map((issue,i)=><p className="warning" key={i}>{issue}</p>)}
      <h3>Kỹ năng được nhắc đến</h3>
      <p>Kiểm tra đoạn nguồn trước khi thêm vào hồ sơ dưới dạng tự khai.</p>
      {!Object.keys(analysis.skills).length && <p>Chưa tìm thấy kỹ năng trong từ điển hiện tại.</p>}
      {Object.entries(analysis.skills).map(([name,id])=>{
        const source=analysis.chunks.find(c=>c.id===id)
        const added=skills.includes(name)
        return <div className="evidence" key={name}>
          <div className="spread"><b>{name}</b>
            <button disabled={added} onClick={()=>void run(()=>request('/skills',{name,learning:false}),'Đã xác nhận '+name+' vào hồ sơ.')}>
              {added?<Check/>:<Plus/>}{added?'Đã có':'Thêm '+name}</button></div>
          <a href={'#source-'+id}>{source?.page_no?'Trang '+source.page_no+' · ':''}{source?.section_key}</a>
          <p>{source?.body}</p>
        </div>
      })}
      <details><summary>Văn bản đã đọc · {analysis.chunks.length} đoạn</summary>
        {analysis.chunks.map(c=><div key={c.id} id={'source-'+c.id} className="excerpt">
          <small>{c.page_no?'Trang '+c.page_no+' · ':''}{c.section_key}</small><p>{c.body}</p>
          <ConfirmExcerpt body={c.body} run={run}/></div>)}
      </details>
    </div>}
  </div>
}

export function Library({versions,run,skills}:Props) {
  const groups=[...new Set(versions.map(v=>v.id))].map(id=>versions.filter(v=>v.id===id))
  const [upload,setUpload]=useState<Version|'new'|null>(groups.length?null:'new')
  const [rename,setRename]=useState<string>()
  function open(v?:Version){setUpload(v??'new');window.scrollTo(0,0)}
  return <>
    <MatchPermissions key={versions.map(v=>v.version).join(',')}/>
    <div className="spread"><p>{groups.length}/10 CV · {versions.length} phiên bản</p>
      {!upload && <button className="primary" disabled={groups.length>=10} onClick={()=>open()}><Plus/>Tải CV lên</button>}</div>
    {upload && <Upload key={upload==='new'?'new':upload.id} current={upload==='new'?undefined:upload} run={run}
      close={()=>setUpload(null)}/>}
    {groups.length===10 && <p>Đã đủ 10 CV. Bạn vẫn có thể thêm phiên bản mới.</p>}
    {groups.map(group=>{
      const v=group[0]!
      return <article className="sheet" key={v.id}>
        <div className="spread"><h2><FileText/>{v.name}</h2>
          <button onClick={()=>open(v)}><Plus/>Thêm phiên bản</button></div>
        {rename===v.id && <form onSubmit={e=>{e.preventDefault();const name=new FormData(e.currentTarget).get('name')
          void run(async()=>{await request('/resumes/change',{action:'rename',id:v.id,rev:v.rev,name});setRename(undefined)},'Đã đổi tên CV.')}}>
          <label>Tên mới<input name="name" maxLength={120} defaultValue={v.name} required/></label><button>Lưu tên</button></form>}
        {group.map(row=><VersionRow v={row} key={row.version+row.parsing} run={run} skills={skills}/>)}
        <div className="spread">
          <button className="quiet" onClick={()=>setRename(rename===v.id?undefined:v.id)}>{rename===v.id?'Hủy đổi tên':'Đổi tên'}</button>
          <button className="danger" onClick={()=>{if(confirm('Gỡ CV và tất cả phiên bản khỏi thư viện? Quyền đọc cá nhân và mặc định sẽ được gỡ. Tệp đã nộp vẫn được giữ.'))
            void run(async()=>{await request('/resumes/change',{id:v.id,rev:v.rev,action:'archive'});setUpload(null)},'Đã gỡ CV khỏi thư viện.')}}>Gỡ khỏi thư viện</button>
        </div>
      </article>
    })}
    <p className="helper"><ShieldCheck/>Chỉ bạn có thể mở thư viện này. CV mặc định không tự gửi cho nhà tuyển dụng.</p>
  </>
}
