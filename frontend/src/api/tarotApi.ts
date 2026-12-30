import type {
  ApiError,
  Card,
  CardFilter,
  InterpretationResponse,
  Orientation,
  Spread,
  SpreadSummary,
} from '../types/tarot'

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

function toQueryString(params: Record<string, string | undefined>): string {
  const query = new URLSearchParams()

  for (const [key, value] of Object.entries(params)) {
    const cleaned = value?.trim()
    if (cleaned) {
      query.set(key, cleaned)
    }
  }

  const queryString = query.toString()
  return queryString ? `?${queryString}` : ''
}

async function parseApiError(response: Response): Promise<Error> {
  try {
    const body = (await response.json()) as Partial<ApiError>
    const message = body.message || `HTTP ${response.status}`
    return new Error(message)
  } catch {
    return new Error(`HTTP ${response.status}`)
  }
}

async function fetchJson<T>(path: string): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    headers: {
      Accept: 'application/json',
    },
  })

  if (!response.ok) {
    throw await parseApiError(response)
  }

  return (await response.json()) as T
}

export async function getSpreads(): Promise<SpreadSummary[]> {
  return fetchJson<SpreadSummary[]>('/api/spreads')
}

export async function getSpreadById(id: string): Promise<Spread> {
  return fetchJson<Spread>(`/api/spreads/${encodeURIComponent(id)}`)
}

export async function getCards(filter: CardFilter = {}): Promise<Card[]> {
  const query = toQueryString({
    suit: filter.suit,
    search: filter.search,
    number: filter.number,
  })

  return fetchJson<Card[]>(`/api/cards${query}`)
}

export async function getInterpretation(
  cardName: string,
  orientation: Orientation = 'upright',
): Promise<InterpretationResponse> {
  const query = toQueryString({ orientation })
  const encodedName = encodeURIComponent(cardName)
  return fetchJson<InterpretationResponse>(`/api/cards/${encodedName}/interpretation${query}`)
}

export type TarotAnalysisRequest = {
  spreadId: string
  question: string
  selections: Record<string, { cardName: string; orientation: Orientation }>
}

export async function streamTarotAnalysis(
  request: TarotAnalysisRequest,
  onToken: (token: string) => void,
  onActivity: (text: string) => void,
  signal: AbortSignal,
): Promise<void> {
  const response = await fetch(`${API_BASE_URL}/api/ai/readings`, {
    method: 'POST',
    headers: {
      Accept: 'text/event-stream, application/json',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(request),
    signal,
  })

  if (!response.ok) {
    throw await parseApiError(response)
  }
  if (!response.body) {
    throw new Error('Der KI-Stream ist nicht verfügbar.')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let completed = false

  function handleEvent(rawEvent: string) {
    let eventName = 'message'
    const data: string[] = []

    for (const line of rawEvent.split('\n')) {
      if (line.startsWith('event:')) {
        eventName = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        data.push(line.slice(5).replace(/^ /, ''))
      }
    }

    const eventData = data.join('\n')
    if (eventName === 'token') {
      onToken(eventData)
    } else if (eventName === 'activity') {
      onActivity(eventData)
    } else if (eventName === 'error') {
      throw new Error(eventData || 'Die KI-Auswertung ist fehlgeschlagen.')
    } else if (eventName === 'complete') {
      completed = true
    }
  }

  while (true) {
    const { done, value } = await reader.read()
    buffer += decoder.decode(value, { stream: !done }).replace(/\r\n/g, '\n').replace(/\r/g, '\n')
    const events = buffer.split('\n\n')
    buffer = events.pop() ?? ''
    for (const event of events) {
      handleEvent(event)
    }
    if (done) {
      if (buffer.trim()) {
        handleEvent(buffer)
      }
      break
    }
  }

  if (!completed) {
    throw new Error('Die Verbindung zur KI wurde vor Abschluss der Auswertung beendet.')
  }
}

