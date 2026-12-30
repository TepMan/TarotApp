import { afterEach, expect, it, vi } from 'vitest'
import { streamTarotAnalysis } from '../tarotApi'

afterEach(() => {
  vi.unstubAllGlobals()
})

it('akzeptiert JSON-Fehler neben dem Ereignisstream und zeigt die Fehlermeldung', async () => {
  const fetchMock = vi.fn().mockResolvedValue({
    ok: false,
    status: 503,
    json: async () => ({ message: 'Die KI-Auswertung ist deaktiviert.' }),
  })
  vi.stubGlobal('fetch', fetchMock)

  await expect(streamTarotAnalysis(
    { spreadId: 'single-card', question: 'Was ist wichtig?', selections: {} },
    vi.fn(),
    vi.fn(),
    new AbortController().signal,
  )).rejects.toThrow('Die KI-Auswertung ist deaktiviert.')
  expect(fetchMock).toHaveBeenCalledWith(
    expect.stringContaining('/api/ai/readings'),
    expect.objectContaining({
      headers: expect.objectContaining({ Accept: 'text/event-stream, application/json' }),
    }),
  )
})
