import { describe, expect, it } from 'vitest'
import { formatCents, parseDollars, shiftMonth } from './money'

describe('formatCents', () => {
  it.each([
    [0, '$0.00'], [5, '$0.05'], [1234, '$12.34'], [-1234, '-$12.34'], [123456789, '$1,234,567.89'],
  ])('%i -> %s', (cents, text) => expect(formatCents(cents)).toBe(text))
})

describe('parseDollars', () => {
  it.each([
    ['250', 25000], ['250.5', 25050], ['250.05', 25005], ['$1,200.00', 120000], [' 0 ', 0],
  ])('%s -> %i cents', (input, cents) => expect(parseDollars(input)).toBe(cents))

  it.each(['', 'abc', '-5', '1.234', '1..2'])('rejects %s', (input) => expect(parseDollars(input)).toBeNull())

  it('avoids floating point error', () => {
    expect(parseDollars('0.29')).toBe(29) // 0.29 * 100 = 28.999999999999996 in floating point
  })
})

describe('shiftMonth', () => {
  it('crosses year boundaries', () => {
    expect(shiftMonth('2026-12', 1)).toBe('2027-01')
    expect(shiftMonth('2027-01', -1)).toBe('2026-12')
    expect(shiftMonth('2026-11', 0)).toBe('2026-11')
  })
})
