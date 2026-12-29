import { describe, expect, it } from 'vitest'
import { experienceConflict } from './ExperienceCheck'
import { empty } from './model'

describe('Experience review',()=>{
  const draft={...empty,experience:'Không yêu cầu kinh nghiệm'}
  it('retains the two conflicting source excerpts',()=>{
    const mandatory='Từ 1 năm kinh nghiệm'
    expect(experienceConflict({...draft,mandatory})).toEqual([
      {field:'Kinh nghiệm',text:draft.experience},{field:'Yêu cầu bắt buộc',text:mandatory}])
  })
  it('does not treat a preference or Fresher as a hard requirement',()=>{
    expect(experienceConflict({...draft,description:'Ưu tiên 1 năm kinh nghiệm'})).toEqual([])
    expect(experienceConflict({...empty,level:'Fresher',experience:'1 năm kinh nghiệm'})).toEqual([])
  })
})
