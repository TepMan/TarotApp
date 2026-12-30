import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SpreadBoard } from '../SpreadBoard'
import { getCards, getInterpretation, getSpreadById, streamTarotAnalysis } from '../../../api/tarotApi'

vi.mock('../../../api/tarotApi', () => ({
  getSpreadById: vi.fn(),
  getCards: vi.fn(),
  getInterpretation: vi.fn(),
  streamTarotAnalysis: vi.fn(),
}))

const mockGetSpreadById = vi.mocked(getSpreadById)
const mockGetCards = vi.mocked(getCards)
const mockGetInterpretation = vi.mocked(getInterpretation)
const mockStreamTarotAnalysis = vi.mocked(streamTarotAnalysis)

describe('SpreadBoard', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()

    mockGetSpreadById.mockResolvedValue({
      id: 'three-card',
      name: '3-Karten Legung',
      description: 'Klassische Legung',
      tags: ['einsteiger'],
      positions: [
        {
          index: 1,
          key: 'past',
          label: 'Vergangenheit',
          prompt: 'Welche Prägung wirkt noch nach?',
          layoutX: 0,
          layoutY: 0,
        },
        {
          index: 2,
          key: 'present',
          label: 'Gegenwart',
          prompt: 'Was ist jetzt wesentlich?',
          layoutX: 1,
          layoutY: 0,
        },
      ],
    })

    mockGetCards.mockResolvedValue([
      {
        name: 'Der Narr',
        suit: 'Große Arkana',
        number: '0',
        kernbotschaft: 'Neubeginn',
        psychologischAufrecht: 'Mut',
        psychologischUmgekehrt: 'Risiko',
        anwendungsfelder: {},
        archetyp: 'Suchender',
        imageFile: '00_Fool.jpg',
        imagePath: '/images/00_Fool.jpg',
      },
      {
        name: 'Der Magier',
        suit: 'Große Arkana',
        number: 'I',
        kernbotschaft: 'Wille',
        psychologischAufrecht: 'Klarheit',
        psychologischUmgekehrt: 'Manipulation',
        anwendungsfelder: {},
        archetyp: 'Meister',
        imageFile: '01_Magician.jpg',
        imagePath: '/images/01_Magician.jpg',
      },
    ])

    mockGetInterpretation.mockResolvedValue({
      name: 'Der Narr',
      suit: 'Große Arkana',
      number: '0',
      orientation: 'upright',
      kernbotschaft: 'Neubeginn',
      psychologie: 'Mut und Offenheit',
      anwendungsfelder: {},
      archetyp: 'Suchender',
      imageFile: '00_Fool.jpg',
      imagePath: '/images/00_Fool.jpg',
    })
  })

  it('zeigt Fehler, wenn dieselbe Karte in einer zweiten Position gewählt wird', async () => {
    render(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)

    await screen.findByText(/Vergangenheit/i)

    const tiles = screen.getAllByRole('combobox', {
      name: /Karte/i,
    })

    fireEvent.change(tiles[0], { target: { value: 'Der Narr' } })
    fireEvent.change(tiles[1], { target: { value: 'Der Narr' } })

    await waitFor(() => {
      expect(
        screen.getByText(/Diese Karte ist bereits in #1 \(Vergangenheit\) gewählt/i),
      ).toBeInTheDocument()
    })
  })

  it('übernimmt Enter auf eindeutigen Suchtreffer', async () => {
    render(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)

    await screen.findByText(/Vergangenheit/i)

    const firstInput = screen.getAllByRole('combobox', { name: /Karte/i })[0]
    fireEvent.change(firstInput, { target: { value: 'Magier' } })
    fireEvent.keyDown(firstInput, { key: 'Enter' })

    await waitFor(() => {
      const firstTile = screen.getAllByText(/Gewählt:/i)[0].closest('.spread-position-tile')
      expect(within(firstTile as HTMLElement).getByText(/Gewählt: Der Magier/i)).toBeInTheDocument()
    })
  })

  it('setzt Kartenauswahl beim Wechsel der Legung zurück', async () => {
    mockGetSpreadById.mockImplementation(async (id: string) => {
      if (id === 'celtic-cross') {
        return {
          id: 'celtic-cross',
          name: 'Keltisches Kreuz',
          description: 'Klassische Legung',
          tags: ['klassisch'],
          positions: [
            {
              index: 4,
              key: 'past',
              label: 'Vergangenheit',
              prompt: 'Was liegt hinter dir?',
              layoutX: 0,
              layoutY: 1,
            },
          ],
        }
      }

      return {
        id: 'three-card',
        name: '3-Karten Legung',
        description: 'Klassische Legung',
        tags: ['einsteiger'],
        positions: [
          {
            index: 1,
            key: 'past',
            label: 'Vergangenheit',
            prompt: 'Welche Prägung wirkt noch nach?',
            layoutX: 0,
            layoutY: 0,
          },
        ],
      }
    })

    const { rerender } = render(<SpreadBoard spreadId="celtic-cross" spreadName="Keltisches Kreuz" />)

    const celticInput = await screen.findByRole('combobox', { name: /Karte/i })
    fireEvent.change(celticInput, { target: { value: 'Der Narr' } })

    await waitFor(() => {
      expect(screen.getByText(/Gewählt: Der Narr/i)).toBeInTheDocument()
    })

    rerender(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)

    const threeCardInput = await screen.findByRole('combobox', { name: /Karte/i })
    expect((threeCardInput as HTMLInputElement).value).toBe('')
    expect(screen.queryByText(/Gewählt:/i)).not.toBeInTheDocument()
  })

  it('übernimmt keine Vorbelegung aus localStorage nach Reload', async () => {
    localStorage.setItem(
      'tarot.reading.v1.three-card',
      JSON.stringify({
        selections: {
          past: { cardName: 'Der Narr', orientation: 'upright' },
        },
        expanded: {
          past: true,
        },
      }),
    )

    render(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)

    const firstInput = await screen.findAllByRole('combobox', { name: /Karte/i })
    expect((firstInput[0] as HTMLInputElement).value).toBe('')
    expect(screen.queryByText(/Gewählt: Der Narr/i)).not.toBeInTheDocument()
  })

  it('startet die KI-Auswertung mit Frage und allen Kartenauswahlen', async () => {
    mockStreamTarotAnalysis.mockImplementation(async (_request, onToken) => {
      onToken('Die Karten zeigen einen Neubeginn.')
    })

    render(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)
    const cardInputs = await screen.findAllByRole('combobox', { name: /Karte/i })
    fireEvent.change(cardInputs[0], { target: { value: 'Der Narr' } })
    fireEvent.change(cardInputs[1], { target: { value: 'Der Magier' } })

    fireEvent.change(screen.getByLabelText('Fragestellung'), {
      target: { value: 'Wie kann ich mich beruflich weiterentwickeln?' },
    })
    const submitButton = screen.getByRole('button', { name: /KI-Auswertung starten/i })
    expect(submitButton).toBeEnabled()
    fireEvent.click(submitButton)

    expect(await screen.findByText('Die Karten zeigen einen Neubeginn.')).toBeInTheDocument()
    expect(mockStreamTarotAnalysis).toHaveBeenCalledWith(
      {
        spreadId: 'three-card',
        question: 'Wie kann ich mich beruflich weiterentwickeln?',
        selections: {
          past: { cardName: 'Der Narr', orientation: 'upright' },
          present: { cardName: 'Der Magier', orientation: 'upright' },
        },
      },
      expect.any(Function),
      expect.any(Function),
      expect.any(AbortSignal),
    )
  })

  it('zeigt während der Berechnung nur den Ladehinweis, wenn Live-Ausgabe deaktiviert ist', async () => {
    let resolveAnalysis: (() => void) | undefined
    mockStreamTarotAnalysis.mockImplementation(async (_request, onToken) => {
      onToken('Teilantwort')
      await new Promise<void>((resolve) => {
        resolveAnalysis = resolve
      })
    })

    render(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)
    const cardInputs = await screen.findAllByRole('combobox', { name: /Karte/i })
    fireEvent.change(cardInputs[0], { target: { value: 'Der Narr' } })
    fireEvent.change(cardInputs[1], { target: { value: 'Der Magier' } })
    fireEvent.change(screen.getByLabelText('Fragestellung'), { target: { value: 'Was ist wichtig?' } })
    fireEvent.click(screen.getByRole('button', { name: /KI-Auswertung starten/i }))

    expect(await screen.findByRole('status')).toHaveTextContent('Die KI arbeitet an deiner Auswertung')
    expect(screen.queryByText('Teilantwort')).not.toBeInTheDocument()

    resolveAnalysis?.()
    expect(await screen.findByText('Teilantwort')).toBeInTheDocument()
  })

  it('zeigt den Antwortstrom, wenn die Live-Ausgabe aktiviert ist', async () => {
    let resolveAnalysis: (() => void) | undefined
    mockStreamTarotAnalysis.mockImplementation(async (_request, onToken, onActivity) => {
      onActivity('Ich ordne die Kartenpositionen ein.')
      await new Promise<void>((resolve) => {
        resolveAnalysis = resolve
      })
      onToken('Laufende Antwort')
    })

    render(<SpreadBoard spreadId="three-card" spreadName="3-Karten Legung" />)
    const cardInputs = await screen.findAllByRole('combobox', { name: /Karte/i })
    fireEvent.change(cardInputs[0], { target: { value: 'Der Narr' } })
    fireEvent.change(cardInputs[1], { target: { value: 'Der Magier' } })
    fireEvent.change(screen.getByLabelText('Fragestellung'), { target: { value: 'Was ist wichtig?' } })
    fireEvent.click(screen.getByLabelText('Modellausgabe während der Berechnung anzeigen'))
    fireEvent.click(screen.getByRole('button', { name: /KI-Auswertung starten/i }))

    expect(await screen.findByText(/Laufende Modell-Ausgabe:/)).toBeInTheDocument()
    expect(screen.getByText(/Ich ordne die Kartenpositionen ein\./)).toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()

    resolveAnalysis?.()
    expect(await screen.findByText('Laufende Antwort')).toBeInTheDocument()
    expect(screen.queryByText(/Laufende Modell-Ausgabe:/)).not.toBeInTheDocument()
  })
})


