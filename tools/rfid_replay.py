#!/usr/bin/env python3
"""Replay RFID events from CSV or JSON into the SOTRANSCO API.

The sender does not write SQLite directly. It uses the same HTTP contract that
an external sensor gateway would use, preserving validation and deduplication.
"""

import argparse
import csv
import json
import sys
import time
import math
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


REQUIRED = {"uidTag", "idLector", "tipo", "recorridoId"}


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archivo", type=Path, help="Archivo CSV o JSON de eventos")
    parser.add_argument("--url", default="http://localhost:8080/api/rfid/pruebas")
    parser.add_argument("--key", required=True, help="X-RFID-Key configurada en el backend")
    parser.add_argument("--device", default="replay-pc")
    parser.add_argument("--canal", default=None, help="Canal que reemplaza el del archivo; si se omite se conserva el CSV")
    parser.add_argument("--speed", type=float, default=0.0,
                        help="Velocidad relativa: 1 usa los intervalos del archivo; 0 envía sin esperar")
    parser.add_argument("--live", action="store_true", help="Ancla el primer evento a ahora; usar --speed 1 para tiempo real")
    parser.add_argument("--rebase-now", action="store_true",
                        help="Desplaza los eventos para que el último ocurra ahora")
    parser.add_argument("--run-id", default="",
                        help="Prefijo para generar mensajeId y recorridoId nuevos")
    parser.add_argument("--dry-run", action="store_true", help="Valida y muestra sin enviar")
    parser.add_argument("--retries", type=int, default=3)
    return parser.parse_args()


def load_events(path):
    with path.open(encoding="utf-8", newline="") as stream:
        if path.suffix.lower() == ".json":
            data = json.load(stream)
            if not isinstance(data, list):
                raise ValueError("El JSON debe contener una lista de eventos")
            return data
        if path.suffix.lower() != ".csv":
            raise ValueError("Usa un archivo .csv o .json")
        return list(csv.DictReader(stream))


def normalize(raw, index, device, channel, run_id):
    missing = REQUIRED - raw.keys()
    if missing:
        raise ValueError(f"Evento {index}: faltan campos {', '.join(sorted(missing))}")
    event = dict(raw)
    original_message = event.get("mensajeId") or f"replay-{index}"
    event["mensajeId"] = f"{run_id}-{original_message}" if run_id else original_message
    event["dispositivoId"] = event.get("dispositivoId") or device
    event["canal"] = channel or event.get("canal") or "tesis-replay"
    if run_id and event.get("recorridoId"):
        event["recorridoId"] = f"{run_id}-{event['recorridoId']}"
    event["idLector"] = int(event["idLector"])
    if not event.get("instante"):
        raise ValueError(f"Evento {index}: instante requerido")
    datetime.fromisoformat(event["instante"].replace("Z", "+00:00"))
    for optional in ("mensajeId", "dispositivoId", "canal", "recorridoId", "fase"):
        if event.get(optional) == "":
            event[optional] = None
    return event


def send(event, url, key, retries):
    payload = json.dumps(event).encode("utf-8")
    request = Request(url, data=payload, method="POST", headers={
        "Content-Type": "application/json",
        "X-RFID-Key": key,
    })
    last_error = None
    for attempt in range(retries + 1):
        try:
            with urlopen(request, timeout=15) as response:
                return response.status, json.loads(response.read().decode("utf-8"))
        except HTTPError as error:
            body = error.read().decode("utf-8", errors="replace")
            if error.code not in {408, 429, 500, 502, 503, 504}:
                raise RuntimeError(f"HTTP {error.code}: {body}") from error
            last_error = RuntimeError(f"HTTP {error.code}: {body}")
        except URLError as error:
            last_error = error
        if attempt < retries:
            time.sleep(min(2 ** attempt, 8))
    raise RuntimeError(f"No se pudo enviar {event['mensajeId']}: {last_error}")


def main():
    args = parse_args()
    if not math.isfinite(args.speed) or args.speed < 0:
        raise ValueError("--speed debe ser un número finito no negativo")
    if args.live and (args.speed != 1 or args.rebase_now):
        raise ValueError("--live requiere --speed 1 y no admite --rebase-now")
    raw_events = load_events(args.archivo)
    events = [normalize(raw, index + 1, args.device, args.canal, args.run_id)
              for index, raw in enumerate(raw_events)]
    stamps = [datetime.fromisoformat(e["instante"].replace("Z", "+00:00")) for e in events]
    if any(t.utcoffset() is None for t in stamps):
        raise ValueError("Todos los instantes requieren zona horaria")
    if any(b < a for a, b in zip(stamps, stamps[1:])):
        raise ValueError("El archivo debe estar ordenado por instante")
    if args.live and events:
        shift = datetime.now(timezone.utc) - stamps[0]
        for event, stamp in zip(events, stamps):
            event["instante"] = (stamp + shift).isoformat()
    if args.rebase_now and events:
        ultimo = datetime.fromisoformat(events[-1]["instante"].replace("Z", "+00:00"))
        desplazamiento = datetime.now(timezone.utc) - ultimo
        for event in events:
            instante = datetime.fromisoformat(event["instante"].replace("Z", "+00:00"))
            event["instante"] = (instante + desplazamiento).isoformat().replace("+00:00", "Z")
    started = time.monotonic()
    first = None
    for index, event in enumerate(events, 1):
        current = datetime.fromisoformat(event["instante"].replace("Z", "+00:00"))
        if first is None:
            first = current
        if args.speed > 0 and not args.dry_run:
            delay = max(0.0, (current - first).total_seconds() / args.speed - (time.monotonic() - started))
            if delay > 0:
                print(f"Esperando {delay:.2f} s hasta {event['tipo']} ({event['instante']})", flush=True)
                time.sleep(delay)
        if args.dry_run:
            print(json.dumps(event, ensure_ascii=False))
            continue
        status, response = send(event, args.url, args.key, args.retries)
        print(f"{index}/{len(events)} {event['mensajeId']} -> HTTP {status} "
              f"aplicada={response.get('aplicada')} duplicado={response.get('duplicado')}", flush=True)
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (ValueError, RuntimeError, OSError, json.JSONDecodeError) as error:
        print(f"Error: {error}", file=sys.stderr)
        raise SystemExit(2)
