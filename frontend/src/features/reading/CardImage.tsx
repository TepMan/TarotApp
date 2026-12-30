import { useState } from 'react'

type CardImageProps = {
  imagePath: string
  name: string
  className: string
}

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

// Die Kartenbilder werden lokal bereitgestellt und sind evtl. nicht vorhanden.
export function CardImage({ imagePath, name, className }: CardImageProps) {
  const [failed, setFailed] = useState(false)

  if (failed) {
    return (
      <div className="card-image-placeholder" role="img" aria-label={`Kartenbild nicht verfügbar: ${name}`}>
        Kein Bild
      </div>
    )
  }

  return (
    <img
      src={`${API_BASE_URL}${imagePath}`}
      alt={`Karte ${name}`}
      className={className}
      loading="lazy"
      onError={() => setFailed(true)}
    />
  )
}
