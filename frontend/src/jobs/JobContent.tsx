import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-react'
import { date, employment, frequency, label, level, mode, salary, type Draft } from './model'

const params=new URLSearchParams(location.search)
const page=Number(params.get('page')||0)
export function Options({values}:{values:Record<string,string>}) {
  return Object.entries(values).map(([k,v])=><option key={k} value={k}>{v}</option>)
}

export function Paging({more}:{more:boolean}) {
  function link(index:number) {
    const p=new URLSearchParams(params)
    p.set('page',String(index))
    return '?'+p
  }
  return page>0||more?<nav aria-label="Phân trang">
    {page>0 && <a href={link(page-1)}><ChevronLeft/>Trước</a>}
    <span>Trang {page+1}</span>{more && <a href={link(page+1)}>Sau<ChevronRight/></a>}
  </nav>:null
}

export function Description({d,end}:{d:Draft;end?:string|null}) {
  function requirements(text:string) {
    return <ul>{text.split('\n').filter(Boolean).map((line,i)=>{
      const count=line.match(/^(\d+):/)?.[1]
      return <li key={i}>{line.includes('|')?
        'Chọn ít nhất '+(count||1)+' trong nhóm '+line.replace(/^\d+:/,'').split('|').join(' · '):line}</li>
    })}</ul>
  }
  return <article className="panel description">
    <div className="spread"><h2>{d.title||'Tiêu đề tin'}</h2><strong className="money">{salary(d)}</strong></div>
    <div className="tags"><span>{label(mode,d.work_mode)}</span><span>{label(employment,d.employment)}</span>
      <span>{label(level,d.level)}</span>{d.flexible && <span>Linh hoạt giờ làm</span>}</div>
    <p><CalendarDays/> Hạn nhận {date(end||d.proposed_end)} · Tuyển {d.headcount} người</p>
    <h3>{d.position} · {d.experience}</h3><p>{d.description}</p>
    <h3>Yêu cầu bắt buộc</h3>{requirements(d.mandatory)}
    {d.preferred && <><h3>Ưu tiên</h3>{requirements(d.preferred)}</>}
    <h3>Địa điểm và lịch làm việc</h3>
    {d.office && <p>Văn phòng tại {d.office}</p>}{d.allowed && <p>Có thể làm từ {d.allowed}</p>}
    <p>{label(frequency,d.onsite_frequency)} · {d.timezone}{d.relocation?' · Cần chuyển nơi ở':''}</p>
    {d.benefits && <><h3>Phúc lợi</h3><p>{d.benefits}</p></>}
    {d.process && <><h3>Quy trình tuyển dụng</h3><p>{d.process}</p></>}
  </article>
}

