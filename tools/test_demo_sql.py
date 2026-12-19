"""Comprueba las métricas publicadas y el tratamiento de visitas incompletas."""
import sqlite3
import unittest

from demo_sql import cargar, resultados


class ResultadosSQL(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        cargar(self.db)

    def tablas(self):
        return {nombre: filas for nombre, _, filas in resultados(self.db)}

    def test_ejemplos_del_readme(self):
        self.assertEqual(self.tablas(), {
            "terminal": [("recorrido-001", 3.0, 5.0, 2.0, 10.0)],
            "exterior": [("Ida", 5, 58.76, 83.48), ("Regreso", 5, 63.6, 105.49)],
        })

    def test_excluye_cierres_invalidos(self):
        self.db.execute("UPDATE tbl_rfid_recibidas SET aplicada = 0 WHERE tipo = 'FIN_SERVICIO'")
        self.db.execute("UPDATE tbl_rfid_recibidas SET anomalia = 'INCOMPLETA' "
                        "WHERE tipo = 'FIN_INTERCAMBIO_EXTERIOR'")
        self.assertEqual(self.tablas(), {"terminal": [], "exterior": []})


if __name__ == "__main__":
    unittest.main()
