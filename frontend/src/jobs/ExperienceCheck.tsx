import type { Draft } from './model'

// Advisory only. Keep the two original excerpts available to the author and reviewer.
export function experienceConflict(d:Draft){
  const fields:[string,string][]=[['Kinh nghiệm',d.experience],['Mô tả',d.description],['Yêu cầu bắt buộc',d.mandatory]]
  const entries=fields
    .flatMap(([field,text])=>text.split(/[.!?;\n]+/).map(t=>({field,text:t.trim()})))
  const waived=entries.find(v=>/không (?:cần|yêu cầu|đòi hỏi) kinh nghiệm|no experience required/i.test(v.text))
  const required=entries.find(v=>!/(không|ưu tiên|điểm cộng|preferred|optional)/i.test(v.text) &&
    /(?:[1-9]\d*|một|hai|ba)\+?\s*(?:tháng|năm|years?|months?)\s*(?:kinh nghiệm|(?:of )?experience)/i.test(v.text))
  return waived && required?[waived,required]:[]
}

export function ExperienceCheck({draft}:{draft:Draft}){
  const conflict=experienceConflict(draft)
  return conflict.length?<div role="alert">
    <strong>Điều kiện kinh nghiệm có thể mâu thuẫn</strong>
    {conflict.map((e,i)=><p key={i}>{e.field} · “{e.text}”</p>)}
    <small>Hãy kiểm tra hai đoạn trước khi quyết định. Cảnh báo theo quy tắc chỉ để tham khảo.</small>
  </div>:null
}
