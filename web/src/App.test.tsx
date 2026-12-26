import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'

const categories = [{ id: 1, name: 'Dining' }, { id: 2, name: 'Transit' }]
const summary = {
  month: '2026-11', incomeCents: 0, spendingCents: 1840, uncategorizedCents: 0,
  categories: [{ categoryId: 2, name: 'Transit', spentCents: 1840, limitCents: null, remainingCents: null, overBudget: false, txnCount: 1 }],
}
const txns = {
  items: [{ id: 7, postedOn: '2026-11-03', description: 'UBER TRIP 8823', amountCents: -1840, categoryId: 2 }],
  total: 1, page: 0, size: 25,
}

function reply(body: unknown, status = 200) {
  return Promise.resolve(new Response(status === 204 ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  }))
}

let fetchMock: ReturnType<typeof vi.fn>

beforeEach(() => {
  fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (url === '/api/categories') return reply(categories)
    if (url.startsWith('/api/summary')) return reply(summary)
    if (url.startsWith('/api/transactions?')) return reply(txns)
    if (url === '/api/transactions/7' && init?.method === 'PATCH') return reply({ ...txns.items[0], categoryId: 1 })
    if (url === '/api/imports') return reply({ batchId: 1, rowsTotal: 9, inserted: 8, duplicates: 0, rejected: 1, categorized: 7, errors: [{ line: 10, reason: 'not a valid date: "2026-13-01"' }] }, 201)
    return reply({ detail: 'unexpected ' + url }, 500)
  })
  vi.stubGlobal('fetch', fetchMock)
})
afterEach(() => vi.unstubAllGlobals())

describe('App', () => {
  it('loads the month summary and transactions', async () => {
    render(<App initialMonth="2026-11" />)
    expect(await screen.findByText('UBER TRIP 8823')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith('/api/summary?month=2026-11', undefined)
  })

  it('sends a PATCH when a transaction is recategorized', async () => {
    render(<App initialMonth="2026-11" />)
    const select = await screen.findByLabelText('Category for UBER TRIP 8823')
    await waitFor(() => expect(screen.getAllByRole('option')).toHaveLength(3))
    await userEvent.selectOptions(select, '1')
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/transactions/7',
      expect.objectContaining({ method: 'PATCH', body: JSON.stringify({ categoryId: 1 }) })))

    fetchMock.mockImplementationOnce(() => reply({ detail: 'category 2 not found' }, 404))
    await userEvent.selectOptions(select, '')
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not change the category: category 2 not found')
  })

  it('moves to the next month across a year boundary', async () => {
    render(<App initialMonth="2026-12" />)
    await userEvent.click(screen.getByRole('button', { name: 'Next month' }))
    expect(screen.getByRole('heading', { name: '2027-01' })).toBeInTheDocument()
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/summary?month=2027-01', undefined))
  })

  it('uploads a CSV and reports what was added and rejected', async () => {
    render(<App initialMonth="2026-11" />)
    const file = new File(['date,description,amount\n'], 'nov.csv', { type: 'text/csv' })
    await userEvent.upload(screen.getByLabelText('Import bank CSV'), file)
    expect(await screen.findByText(/Added 8 of 9 rows, rejected 1\. Auto-categorized 7\./)).toBeInTheDocument()
    expect(screen.getByText('Line 10: not a valid date: "2026-13-01"')).toBeInTheDocument()
    expect(screen.getByLabelText('Import bank CSV')).toHaveValue('')
  })

  it('shows the API error message when loading fails', async () => {
    fetchMock.mockImplementation((url: string) => url.startsWith('/api/summary')
      ? reply({ detail: 'month must look like 2026-11' }, 400) : reply(url === '/api/categories' ? categories : txns))
    render(<App initialMonth="2026-11" />)
    expect(await screen.findByRole('alert')).toHaveTextContent('month must look like 2026-11')
  })
})
