import { useState, type Dispatch } from 'react'
import { ChevronLeft, ChevronRight, CircleCheck, FileText, ListChecks, ScanText } from 'lucide-react'
import { fixture, type Action, type State } from './model'

const { job, cvs } = fixture
type Requirement = typeof job.requirements[number]

function outcome(item: Requirement, partial: boolean) {
  if (partial && (item.id === 'J4' || item.id === 'J6')) {
    return { result:'Chưa thể kiểm tra', explanation:'Thiếu trang 2. Hãy kiểm tra lại tệp trước khi kết luận.', source:null }
  }
  return item
}

export function Document({ version, send, source, partial=false }: {
  version:number
  send?: Dispatch<Action>
  source?:string | null
  partial?:boolean
}) {
  const cv = cvs.find(row => row.version === version)!
  const [page, setPage] = useState(1)
  const docx = cv.version === 3
  const matches = cv.sections.find(section => section.id === source)
  const selectedPage = partial ? 1 : matches?.page ?? page
  const parts = cv.sections.filter(section => docx || selectedPage === section.page)
  return <section className="card document">
    <div className="panel-heading">
      <h2><FileText />{send ? 'CV của bạn' : 'CV đã nộp'}</h2>
      {send ? <select aria-label="Phiên bản CV" value={version}
        onChange={e => send({type:'cv', version:Number(e.target.value)})}>
        {cvs.map(row => <option key={row.version} value={row.version}>CV v{row.version} · {row.version === 2 ? 'PDF' : 'DOCX'}</option>)}
      </select> : <b>v{cv.version}</b>}
    </div>
    <div className="viewer">
      <div className="tools">
        <span>{cv.file}</span>
        {docx ? <span>Theo đoạn</span> : matches ? <b>Nguồn · Trang {selectedPage}/2</b> :
          <div className="inline pages">
            <button aria-label="Trang trước" disabled={selectedPage===1} onClick={()=>setPage(1)}><ChevronLeft/></button>
            <span>Trang {selectedPage}/2</span>
            <button aria-label="Trang sau" disabled={selectedPage===2 || partial} onClick={()=>setPage(2)}><ChevronRight/></button>
          </div>}
      </div>
      <article className="paper">
        <div className="letterhead">
          <div className="portrait">AN</div>
          <div><h3>An</h3><span>Java Backend Developer</span></div>
        </div>
        {parts.map(part=><div className="section" key={part.id}>
          <h4>{part.title}{docx && <small> · {part.id}</small>}</h4>
          <p>{part.id===source ? <mark>{part.text}</mark> : part.text}</p>
        </div>)}
      </article>
    </div>
  </section>
}

export function Compare({ s, send, current:version }: { s:State; send:Dispatch<Action>; current:number }) {
  const [focus, setFocus] = useState('J4')
  const [partial, setPartial] = useState(false)
  const current = job.requirements.find(item=>item.id===focus)!
  const evidence = s.match ? outcome(current, partial) : null
  return <div className="columns">
    {version===4 ? <section className="card padded">
      <h2><ListChecks/>JD v4 · Nộp lại</h2>
      <p>Phiên bản mới đã được duyệt. Chọn CV v3 để thử nộp lại sau khi rút đơn cũ.</p>
      <p>J1–J6 thuộc JD v3. Bản mẫu chưa có kết quả đối chiếu cho JD v4.</p>
    </section> : <section className="card">
      <div className="panel-heading">
        <h2><ListChecks />Yêu cầu công việc</h2>
        <span className="badge">{job.requirements.length} mục</span>
      </div>
      <div className="criteria">
        {job.requirements.map(item => {
          const result = s.match ? outcome(item,partial).result : item.kind
          const positive = ['Đạt bộ lọc','Đạt điều kiện','Có đề cập','Có mô tả sử dụng'].includes(result)
          return <button key={item.id} aria-pressed={focus===item.id} onClick={()=>setFocus(item.id)}>
            <span className="code">{item.id}</span>
            <span>{item.title}</span>
            <span className={'hint ' + (s.match ? positive ? 'ok' : 'warn' : '')}>{result}</span>
            <ChevronRight/>
          </button>
        })}
      </div>
      <div className="callout" aria-live="polite">
        <h3>{evidence ? <CircleCheck/> : <ScanText/>}{current.id} · {evidence?.result ?? current.kind}</h3>
        <p>{evidence?.explanation ?? (current.rule ? 'Cần cả Spring Boot và PostgreSQL. Bạn có thể tự kiểm tra CV hoặc cho phép đối chiếu.' :
          'Bạn có thể tự xem CV trước khi nộp. Đối chiếu bằng AI là tùy chọn.')}</p>
        {evidence?.source?.startsWith('cv') && <small>Nguồn · {evidence.source}</small>}
      </div>
      {s.match && <label className="check"><input type="checkbox" checked={partial}
        onChange={e=>setPartial(e.target.checked)} /> Mô phỏng thiếu trang 2</label>}
    </section>}
    <Document key={s.cv} version={s.cv} source={evidence?.source} partial={s.match && partial} send={send}/>
  </div>
}
