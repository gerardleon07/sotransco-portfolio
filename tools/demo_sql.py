"""Análisis local de dos CSV de ejemplo. Solo usa la biblioteca estándar."""
import csv
import sqlite3
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SQL = ROOT / "sql"
EPOCH = datetime(1970, 1, 1, tzinfo=timezone.utc)


def cargar(db):
    # Proyección de EsquemaBackend para análisis sin credenciales ni servidor.
    # El UID de prueba sustituye al identificador interno de autobús.
    db.execute("""
        CREATE TABLE tbl_rfid_recibidas (
            entorno TEXT, canal TEXT, dispositivo TEXT, mensaje_id TEXT,
            bus_id_interno TEXT, recorrido_id TEXT, id_lector INTEGER,
            instante_ms INTEGER, tipo TEXT, fase TEXT, aplicada INTEGER, anomalia TEXT,
            UNIQUE(entorno, dispositivo, mensaje_id)
        )
    """)
    for archivo in ("escenario_tesis.csv", "observaciones_53c_20261106.preparadas.csv"):
        with (ROOT / "tools" / archivo).open(encoding="utf-8-sig", newline="") as f:
            for r in csv.DictReader(f):
                instante = datetime.fromisoformat(r["instante"].replace("Z", "+00:00"))
                delta = instante - EPOCH
                ms = (delta.days * 86400 + delta.seconds) * 1000 + delta.microseconds // 1000
                db.execute("""
                    INSERT INTO tbl_rfid_recibidas VALUES
                    ('PRUEBA', ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, NULL)
                """, (r["canal"], r["dispositivoId"], r["mensajeId"], r["uidTag"],
                      r["recorridoId"], int(r["idLector"]), ms, r["tipo"], r["fase"] or None))


def resultados(db):
    db.executescript((SQL / "visitas.sql").read_text(encoding="utf-8"))
    for nombre in ("terminal", "exterior"):
        cursor = db.execute((SQL / f"{nombre}.sql").read_text(encoding="utf-8"))
        yield nombre, [col[0] for col in cursor.description], cursor.fetchall()


if __name__ == "__main__":
    with sqlite3.connect(":memory:") as db:
        cargar(db)
        for nombre, columnas, filas in resultados(db):
            print(f"\n{nombre}.sql")
            tabla = [columnas] + [list(map(str, fila)) for fila in filas]
            anchos = [max(map(len, col)) for col in zip(*tabla)]
            for fila in tabla:
                print("  ".join(valor.ljust(n) for valor, n in zip(fila, anchos)))
