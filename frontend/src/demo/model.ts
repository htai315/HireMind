import fixture from '../../../tests/fixtures/m0/scenario.json'

export { fixture }
export type Role = 'an' | 'lan' | 'minh' | 'repB' | 'guest'
export type Stage = 'NONE' | 'APPLIED' | 'REVIEWING' | 'SHORTLISTED' | 'INTERVIEW_SCHEDULED'
  | 'INTERVIEWED' | 'OFFERED' | 'OFFER_ACCEPTED' | 'HIRED' | 'OFFER_DECLINED' | 'WITHDRAWN'
type Schedule = 'NONE' | 'PENDING_CONFIRMATION' | 'CHANGE_REQUESTED' | 'CONFIRMED' | 'COMPLETED'
export interface State {
  role: Role
  cv: number
  review: number
  ai: boolean
  match: boolean
  restricted: boolean
  stage: Stage
  history: Stage[]
  application: typeof fixture.examples.original | null
  recruiterAI: boolean
  note: string
  schedule: Schedule
  secondSlot: boolean
  closed: Array<typeof fixture.examples.original>
}
export type Action =
  | { type: 'role'; role: Role }
  | { type: 'cv'; version: number }
  | { type: 'submit'; cv: number; jd: number; consent?: boolean }
  | { type: 'note'; text: string }
  | { type: 'reset' | 'ai' | 'grant' | 'revoke' | 'revokeRecruiter' | 'withdraw' | 'approve'
      | 'startReview' | 'publish4' | 'restrict' | 'advance' | 'confirm' | 'reschedule' | 'accept' | 'decline' }

export function initial(): State {
  return {
    role:'an', cv:2, review:4, ai:true, restricted:false, match:false, recruiterAI:false,
    stage:'NONE', history:[], application:null, note:'', schedule:'NONE', secondSlot:false, closed:[],
  }
}

// The approval exercise starts before company verification. JD v1 is never public.
export function jobVersion(s: State) {
  return s.review < 3 ? 0 : s.review === 3 ? 2 : s.review === 4 ? 3 : 4
}
export function filterJob(job: typeof fixture.searchExamples[number]) {
  if (job.status !== 'OPEN') return 'INACTIVE'
  if (job.floor === null || job.basis !== fixture.profile.basis) return 'UNKNOWN'
  return job.floor < fixture.profile.minimum ? 'BELOW_MINIMUM' : 'INCLUDE'
}

export const ended = (s: State) => ['HIRED','WITHDRAWN','OFFER_DECLINED'].includes(s.stage)
export const canWithdraw = (s: State) =>
  s.role === 'an' && ['APPLIED','REVIEWING','SHORTLISTED','INTERVIEW_SCHEDULED','INTERVIEWED'].includes(s.stage)
export const canApply = (s: State) =>
  s.role === 'an' && !s.restricted && jobVersion(s) >= 3 &&
  (s.stage === 'NONE' || (s.stage === 'WITHDRAWN' && s.closed.length < 2))

// This is a UI simulation with synthetic inputs, not server-side authorization.
export function canRead(s: State) {
  return !!s.application && (s.role === 'an' || (s.role === 'lan' && !s.restricted && !ended(s)
    && s.application.company === fixture.job.owner && s.application.job === fixture.job.id
    && s.role === fixture.job.recruiter))
}
export function snapshot(s: State) {
  return canRead(s) ? s.application : null
}

function move(s: State, stage: Stage): State {
  const next = { ...s, stage, history:[...s.history, stage] }
  if (ended(next)) return { ...next, recruiterAI:false, note:'', schedule:'NONE', secondSlot:false }
  return next
}

function advance(s: State): State {
  switch (s.stage) {
    case 'APPLIED': return move(s,'REVIEWING')
    case 'REVIEWING': return move(s,'SHORTLISTED')
    case 'SHORTLISTED': return move({ ...s, schedule:'PENDING_CONFIRMATION' },'INTERVIEW_SCHEDULED')
    case 'INTERVIEW_SCHEDULED':
      if (s.schedule === 'CHANGE_REQUESTED') return { ...s, schedule:'CONFIRMED', secondSlot:true }
      return s.schedule === 'CONFIRMED' ? move({ ...s, schedule:'COMPLETED' },'INTERVIEWED') : s
    case 'INTERVIEWED': return move(s,'OFFERED')
    case 'OFFER_ACCEPTED': return move(s,'HIRED')
    default: return s
  }
}

export function reduce(s: State, a: Action): State {
  if (a.type === 'reset') return initial()
  if (a.type === 'role') return { ...s, role:a.role }
  if (a.type === 'ai') return { ...s, ai:!s.ai, match:false }
  if (s.role === 'minh') {
    if (a.type === 'startReview') return { ...initial(), role:'minh', review:0 }
    if (a.type === 'restrict' && s.review >= 3) return { ...s, restricted:true, match:false, recruiterAI:false }
    if (a.type === 'approve' && s.review < 4) return { ...s, review:s.review + 1 }
    if (a.type === 'publish4' && s.review === 4 && !s.restricted) return { ...s, review:5, match:false }
  }
  if (s.role === 'lan' && canRead(s)) {
    if (a.type === 'note') return { ...s, note:a.text }
    if (a.type === 'advance') return advance(s)
  }
  if (s.role !== 'an') return s
  switch (a.type) {
    case 'cv':
      return fixture.cvs.some(c=>c.version===a.version) ? { ...s, cv:a.version, match:false } : s
    case 'grant':
      return s.cv===2 && jobVersion(s)===3 && s.ai && !s.restricted ? { ...s, match:true } : s
    case 'revoke': return { ...s, match:false }
    case 'revokeRecruiter': return { ...s, recruiterAI:false }
    case 'submit': {
      if (!canApply(s) || a.cv !== s.cv || a.jd !== jobVersion(s)) return s
      const cv = fixture.cvs.find(c=>c.version===a.cv)
      if (!cv) return s
      const example = a.jd===4 ? fixture.examples.reapply : fixture.examples.original
      const id = s.closed.length ? 'HM-025' : 'HM-017'
      const application = { ...example, id, cv:a.cv, source:a.cv===2?'cv2-s04':'cv3-s03',
        contact:a.cv===2 ? fixture.examples.original.contact : fixture.examples.reapply.contact }
      return move({ ...s, application, history:[], schedule:'NONE', secondSlot:false, note:'',
        recruiterAI:!!a.consent && s.ai }, 'APPLIED')
    }
    case 'withdraw':
      if (!s.application || !canWithdraw(s)) return s
      return move({ ...s, closed:[...s.closed,s.application] },'WITHDRAWN')
    case 'reschedule':
      return s.schedule==='PENDING_CONFIRMATION' ? { ...s, schedule:'CHANGE_REQUESTED' } : s
    case 'confirm':
      return s.schedule==='PENDING_CONFIRMATION' ? { ...s, schedule:'CONFIRMED' } : s
    case 'accept': return s.stage==='OFFERED' ? move(s,'OFFER_ACCEPTED') : s
    case 'decline': return s.stage==='OFFERED' ? move(s,'OFFER_DECLINED') : s
    default: return s
  }
}
