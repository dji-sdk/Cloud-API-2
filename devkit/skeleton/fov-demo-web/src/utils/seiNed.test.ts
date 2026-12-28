// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest'
import { opticalAxisNed, rotateZYX } from './seiNed'

describe('seiNed', () => {
  it('optical axis should point +Z when angles are zero', () => {
    expect(opticalAxisNed(0, 0, 0)).toEqual([0, 0, 1])
  })

  it('should rotate +X to +Y when yaw is 90 degrees', () => {
    const [n, e, d] = rotateZYX([1, 0, 0], 90, 0, 0)
    expect(n).toBeCloseTo(0)
    expect(e).toBeCloseTo(1)
    expect(d).toBeCloseTo(0)
  })
})
