import { describe, expect, it } from 'vitest'
import { initial, reduce, snapshot, jobVersion, canRead, filterJob, fixture, type Action } from '../src/demo/model'

const run = (...actions: Action[]) => actions.reduce(reduce, initial())
const submit: Action = {type:'submit', cv:2, jd:3}
const an: Action = {type:'role', role:'an'}
const lan: Action = {type:'role', role:'lan'}
const advance: Action = {type:'advance'}

describe('Synthetic M0 flows', () => {
  it('keeps application identity, contacts and versions when a later CV is selected', () => {
    const result = run(submit, submit, {type:'cv', version:3}, lan)
    expect(result.history).toEqual(['APPLIED'])
    expect(snapshot(result)).toMatchObject({id:'HM-017', cv:2, jd:3, contact:'an@example.test'})
    expect(canRead(result)).toBe(true)
  })
  it('protects snapshots across roles, cancellation and suspension', () => {
    for (const role of ['repB','minh','guest'] as const) {
      const result = run(submit, {type:'role', role}, advance)
      expect(canRead(result)).toBe(false)
      expect(result.stage).toBe('APPLIED')
    }
    expect(canRead(run(submit,{type:'withdraw'},lan))).toBe(false)
    expect(canRead(run(submit,{type:'role',role:'minh'},{type:'restrict'},lan))).toBe(false)
  })
  it('allows manual application with AI off and reapplication through the v4 branch', () => {
    const result=run({type:'ai'},submit,lan,advance,an,{type:'withdraw'},{type:'role',role:'minh'},
      {type:'publish4'},an,{type:'cv',version:3},{type:'submit',cv:3,jd:4})
    expect(snapshot(result)).toMatchObject({id:'HM-025', cv:3, jd:4})
    expect(result.closed).toMatchObject([{id:'HM-017', cv:2, jd:3, contact:'an@example.test'}])
    expect(result.note).toBe('')
    expect(result.ai).toBe(false)
  })
  it('never publishes the contradictory JD and keeps v2 visible during review', () => {
    const review: Action={type:'startReview'}
    const approve: Action={type:'approve'}
    const start = [{type:'role',role:'minh'} as Action,review]
    expect(jobVersion(run(...start,approve,approve))).toBe(0)
    expect(jobVersion(run(...start,approve,approve,approve))).toBe(2)
    expect(jobVersion(run(...start,approve,approve,approve,approve))).toBe(3)
    expect(run(...start,an,submit).stage).toBe('NONE')
  })
  it('separates the personal and recruiter grants and invalidates revoked output', () => {
    const matched = run({type:'grant'})
    expect(matched.match).toBe(true)
    expect(run({type:'grant'},{type:'revoke'}).match).toBe(false)
    expect(run({type:'grant'},{type:'cv',version:3}).match).toBe(false)
    expect(run({type:'grant'},submit).recruiterAI).toBe(false)
    expect(run(submit,lan,{type:'grant'}).match).toBe(false)
  })
  it('guards interview and offer transitions, then closes recruiter access', () => {
    const result=run(submit,lan,advance,advance,advance,advance)
    expect(result.stage).toBe('INTERVIEW_SCHEDULED')
    const end=[an, {type:'reschedule'},lan,advance,advance,advance,advance,an,{type:'accept'},lan,advance] as Action[]
    const final = end.reduce(reduce,result)
    expect(final.history).toEqual(['APPLIED','REVIEWING','SHORTLISTED','INTERVIEW_SCHEDULED',
      'INTERVIEWED','OFFERED','OFFER_ACCEPTED','HIRED'])
    expect(canRead(final)).toBe(false)
    expect(reduce(final,an).stage).toBe('HIRED')
  })
  it('keeps a signed offer separate from hiring and never reopens a declined application',()=>{
    const result=run(submit,lan,advance,advance,advance,an,{type:'confirm'},lan,advance,advance,an,{type:'decline'},submit)
    expect(result.stage).toBe('OFFER_DECLINED')
  })
  it('checks the salary lower bound and availability before ranking', () => {
    expect(fixture.searchExamples.map(filterJob)).toEqual(['INCLUDE','BELOW_MINIMUM','UNKNOWN','INACTIVE'])
  })
})
