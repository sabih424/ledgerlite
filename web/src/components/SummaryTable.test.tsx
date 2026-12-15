import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { MonthSummary } from '../api'
import { SummaryTable } from './SummaryTable'

const summary: MonthSummary = {
  month: '2026-11', incomeCents: 251200, spendingCents: 14855, uncategorizedCents: 4000,
  categories: [
    { categoryId: 1, name: 'Dining', spentCents: 3595, limitCents: 3000, remainingCents: -595, overBudget: true, txnCount: 3 },
    { categoryId: 2, name: 'Groceries', spentCents: 4220, limitCents: 20000, remainingCents: 15780, overBudget: false, txnCount: 2 },
    { categoryId: 3, name: 'Rent', spentCents: 0, limitCents: null, remainingCents: null, overBudget: false, txnCount: 0 },
  ],
}

describe('SummaryTable', () => {
  it('shows totals and flags categories over budget', () => {
    render(<SummaryTable summary={summary} onSetBudget={vi.fn()} onSelectCategory={vi.fn()} />)
    expect(screen.getByText('$2,512.00')).toBeInTheDocument()
    const dining = screen.getByRole('button', { name: 'Dining' }).closest('tr')!
    expect(dining).toHaveClass('over')
    expect(within(dining).getByText('$5.95 over')).toBeInTheDocument()
    const groceries = screen.getByRole('button', { name: 'Groceries' }).closest('tr')!
    expect(groceries).not.toHaveClass('over')
    expect(within(groceries).getByText('$157.80')).toBeInTheDocument()
    expect(screen.getByRole('progressbar', { name: 'Groceries budget used' })).toHaveAttribute('aria-valuenow', '21')
  })

  it('saves a new budget in cents', async () => {
    const onSetBudget = vi.fn().mockResolvedValue(undefined)
    render(<SummaryTable summary={summary} onSetBudget={onSetBudget} onSelectCategory={vi.fn()} />)
    await userEvent.click(screen.getByRole('button', { name: 'Set budget' }))
    await userEvent.type(screen.getByLabelText('Rent budget'), '1,450.50')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(onSetBudget).toHaveBeenCalledWith(3, 145050)
  })

  it('refuses an invalid amount without calling the API', async () => {
    const onSetBudget = vi.fn()
    render(<SummaryTable summary={summary} onSetBudget={onSetBudget} onSelectCategory={vi.fn()} />)
    await userEvent.click(screen.getByRole('button', { name: 'Set budget' }))
    await userEvent.type(screen.getByLabelText('Rent budget'), '12.345')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(onSetBudget).not.toHaveBeenCalled()
    expect(screen.getByRole('alert')).toHaveTextContent('Enter an amount')
  })

  it('filters by category when a name is clicked', async () => {
    const onSelect = vi.fn()
    render(<SummaryTable summary={summary} onSetBudget={vi.fn()} onSelectCategory={onSelect} />)
    await userEvent.click(screen.getByRole('button', { name: 'Groceries' }))
    expect(onSelect).toHaveBeenCalledWith(2)
  })
})
