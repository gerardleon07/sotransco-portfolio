#!/usr/bin/env python3
"""Prepare manual observations as validated RFID replay events.

This tool never contacts the backend. It converts a CSV of reviewed manual
observations into the CSV contract consumed by rfid_replay.py.
"""

import argparse
import csv
import re
import sys
from datetime import datetime, timedelta
from pathlib import Path


OUTPUT_FIELDS = [
    "mensajeId", "dispositivoId", "canal", "uidTag", "idLector",
    "instante", "tipo", "recorridoId", "fase",
]
REQUIRED = {"mascara", "ramal", "idLector", "tipo", "recorridoId"}
TYPES = {
    "DETECCION", "LLEGADA_SISTEMA", "ENTRADA_POSICION", "SALIDA_POSICION",
    "INICIO_SERVICIO", "FIN_SERVICIO", "SALIDA_SISTEMA",
    "INICIO_INTERCAMBIO_EXTERIOR", "FIN_INTERCAMBIO_EXTERIOR",
}
SERVICE_TYPES = {"INICIO_SERVICIO", "FIN_SERVICIO"}
EXTERIOR_TYPES = {"INICIO_INTERCAMBIO_EXTERIOR", "FIN_INTERCAMBIO_EXTERIOR"}
PHASES = {"DESEMBARQUE", "ABORDAJE", "INTERCAMBIO"}
RAMAL_TAGS = {
    "53A": "TAG-TEST-A01",
    "53C": "TAG-RFID-BUS-01",
    "53D": "TAG-TEST-D01",
    "53E": "TAG-TEST-E01",
    "53G": "TAG-TEST-G01",
    "53J": "TAG-TEST-J01",
    "53K": "TAG-TEST-K01",
}
TANDEM_ROUTES = {"53E", "53G"}
EXTERIOR_ROUTES = {"53C", "53K"}


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("entrada", type=Path, help="CSV de fichas revisadas")
    parser.add_argument("salida", type=Path, help="CSV de eventos preparados")
    parser.add_argument("--device", default="observacion-manual-20261106")
    parser.add_argument("--canal", default="observacion-20261106")
    parser.add_argument("--uid-map", type=Path,
                        help="CSV opcional mascara,uidTag,ramal para sobrescribir el mapa")
    return parser.parse_args()


def load_uid_map(path):
    mapping = dict(RAMAL_TAGS)
    if not path:
        return mapping
    with path.open(encoding="utf-8", newline="") as stream:
        for line, row in enumerate(csv.DictReader(stream), 2):
            required = {"mascara", "uidTag", "ramal"} - row.keys()
            if required:
                raise ValueError(f"{path}:{line}: faltan columnas {', '.join(sorted(required))}")
            mask, uid, route = row["mascara"].strip(), row["uidTag"].strip(), row["ramal"].strip()
            if not mask or not uid or not route:
                raise ValueError(f"{path}:{line}: mascara, uidTag y ramal son obligatorios")
            mapping[mask] = uid
    return mapping


def normalize_route(value):
    route = value.strip().upper().replace("RUTA_", "").replace("-", "")
    if not re.fullmatch(r"53[A-Z]", route):
        raise ValueError(f"ramal inválido: {value!r}")
    return route


def load_rows(path):
    with path.open(encoding="utf-8", newline="") as stream:
        rows = list(csv.DictReader(stream))
    if not rows:
        raise ValueError("la ficha no contiene filas")
    missing = REQUIRED - set(rows[0].keys())
    if missing:
        raise ValueError(f"faltan columnas: {', '.join(sorted(missing))}")
    temporal = set(rows[0].keys())
    if not {"fecha", "hora"}.issubset(temporal) and not {"tiempoRelativo", "horaBase"}.issubset(temporal):
        raise ValueError("use fecha/hora o tiempoRelativo/horaBase para conservar el tiempo relativo")
    return rows


def parse_instant(row, line):
    if row.get("tiempoRelativo", "").strip() or row.get("horaBase", "").strip():
        relative = row.get("tiempoRelativo", "").strip()
        base = row.get("horaBase", "").strip()
        if not relative or not base:
            raise ValueError(f"fila {line}: tiempoRelativo y horaBase deben aparecer juntos")
        try:
            parts = relative.split(":")
            if len(parts) != 3:
                raise ValueError
            hours = int(parts[0])
            minutes = int(parts[1])
            seconds = float(parts[2])
            if hours < 0 or minutes < 0 or not 0 <= seconds < 60:
                raise ValueError
            delta = timedelta(hours=hours, minutes=minutes, seconds=seconds)
            return datetime.fromisoformat(base) + delta
        except ValueError as exc:
            raise ValueError(f"fila {line}: tiempo relativo u hora base inválidos") from exc
    try:
        return datetime.fromisoformat(
            f"{row['fecha'].strip()}T{row['hora'].strip()}-06:00"
        )
    except (KeyError, ValueError) as exc:
        raise ValueError(f"fila {line}: fecha/hora inválidas; use America/El_Salvador") from exc


def prepare(rows, uid_map, device, channel):
    output = []
    seen_messages = set()
    seen_visits = {}
    for line, row in enumerate(rows, 2):
        route = normalize_route(row["ramal"])
        mask = row["mascara"].strip()
        uid = row.get("uidTag", "").strip() or uid_map.get(mask) or uid_map.get(route)
        if not uid:
            raise ValueError(f"fila {line}: no existe uidTag para {mask!r}/{route}")

        kind = row["tipo"].strip().upper()
        if kind not in TYPES:
            raise ValueError(f"fila {line}: tipo no admitido: {kind}")
        if route == "53K":
            raise ValueError(f"fila {line}: no hay observaciones 53K en esta jornada")
        if kind in EXTERIOR_TYPES and route not in EXTERIOR_ROUTES:
            raise ValueError(f"fila {line}: {kind} solo se admite en puntos exteriores")
        if route in EXTERIOR_ROUTES and kind not in {"DETECCION", *EXTERIOR_TYPES}:
            raise ValueError(f"fila {line}: tipo exterior no admitido para {route}: {kind}")
        if route == "53C" and kind == "DETECCION":
            raise ValueError(f"fila {line}: use INICIO_INTERCAMBIO_EXTERIOR o FIN_INTERCAMBIO_EXTERIOR para 53C")
        phase = row.get("fase", "").strip().upper() or None
        if kind in SERVICE_TYPES and phase not in PHASES:
            raise ValueError(f"fila {line}: fase obligatoria para {kind}")
        if kind not in SERVICE_TYPES and phase:
            raise ValueError(f"fila {line}: fase no permitida para {kind}")

        instant = parse_instant(row, line)

        try:
            reader = int(row["idLector"])
        except ValueError as exc:
            raise ValueError(f"fila {line}: idLector debe ser entero") from exc
        if reader < 1 or reader > 65535:
            raise ValueError(f"fila {line}: idLector fuera de rango")
        if route in TANDEM_ROUTES and reader not in {1, 2}:
            raise ValueError(f"fila {line}: {route} requiere lector 1 (2A) o 2 (2B)")
        if route == "53C" and reader not in {7, 8}:
            raise ValueError(f"fila {line}: 53C requiere lector 7 (EXT-IDA) u 8 (EXT-REG)")

        visit = row["recorridoId"].strip()
        if not visit:
            raise ValueError(f"fila {line}: recorridoId obligatorio")
        previous_route = seen_visits.setdefault(visit, route)
        if previous_route != route:
            raise ValueError(f"fila {line}: {visit} mezcla ramales {previous_route} y {route}")

        message = row.get("mensajeId", "").strip() or f"obs-20261106-{line - 1:04d}"
        if message in seen_messages:
            raise ValueError(f"fila {line}: mensajeId repetido: {message}")
        seen_messages.add(message)

        output.append({
            "mensajeId": message,
            "dispositivoId": device,
            "canal": channel,
            "uidTag": uid,
            "idLector": reader,
            "instante": instant.isoformat(),
            "tipo": kind,
            "recorridoId": visit,
            "fase": phase or "",
        })
    output.sort(key=lambda event: event["instante"])
    return output


def main():
    args = parse_args()
    rows = load_rows(args.entrada)
    events = prepare(rows, load_uid_map(args.uid_map), args.device, args.canal)
    args.salida.parent.mkdir(parents=True, exist_ok=True)
    with args.salida.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=OUTPUT_FIELDS)
        writer.writeheader()
        writer.writerows(events)
    print(f"{len(events)} eventos preparados en {args.salida}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError) as error:
        print(f"Error: {error}", file=sys.stderr)
        raise SystemExit(2)
