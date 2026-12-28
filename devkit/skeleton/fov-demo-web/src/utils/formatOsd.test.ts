// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest'
import { formatFlightTime, formatSpeedMps } from './formatOsd'

describe('formatOsd', () => {
  it('should format speed with one decimal', () => {
    expect(formatSpeedMps(12.34)).toBe('12.3 m/s')
  })

  it('should format null speed as --', () => {
    expect(formatSpeedMps(null)).toBe('--')
  })

  it('should format flight time as m:ss', () => {
    expect(formatFlightTime(65)).toBe('1:05')
  })
})
