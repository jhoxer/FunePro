package com.funeingresos.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

class IngresosDb(context: Context) : SQLiteOpenHelper(context, NOMBRE, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLA (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL,
                empresa TEXT NOT NULL,
                tipo TEXT NOT NULL,
                fecha TEXT NOT NULL,
                monto REAL NOT NULL,
                abonado REAL NOT NULL DEFAULT 0,
                notas TEXT NOT NULL DEFAULT '',
                hora_min INTEGER NOT NULL DEFAULT -1,
                telefono TEXT NOT NULL DEFAULT '',
                preservacion TEXT NOT NULL DEFAULT '',
                tanatologo TEXT NOT NULL DEFAULT '',
                pickup TEXT NOT NULL DEFAULT '',
                destino TEXT NOT NULL DEFAULT '',
                reconstruccion INTEGER NOT NULL DEFAULT 0,
                protesis INTEGER NOT NULL DEFAULT 0,
                costo REAL NOT NULL DEFAULT 0,
                fotos TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        crearIndices(db)
        crearTablaFacturas(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) crearIndices(db)
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN hora_min INTEGER NOT NULL DEFAULT -1")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN telefono TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN preservacion TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN tanatologo TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN pickup TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN destino TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN reconstruccion INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN protesis INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN costo REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $TABLA ADD COLUMN fotos TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 5) db.execSQL("DROP TABLE IF EXISTS plantillas")
        if (oldVersion < 6) {
            crearTablaFacturas(db)
            migrarFacturas(db)
        }
        if (oldVersion in 6 until 7) {
            db.execSQL("ALTER TABLE $TABLA_FACTURAS ADD COLUMN archivo TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLA_FACTURAS ADD COLUMN tamano INTEGER NOT NULL DEFAULT 0")
        }
    }

    fun todos(): List<Ingreso> = consultar(null, null)

    fun buscar(texto: String): List<Ingreso> {
        if (texto.isBlank()) return todos()
        val like = "%$texto%"
        return consultar(
            "nombre LIKE ? OR empresa LIKE ? OR tipo LIKE ? OR notas LIKE ?",
            arrayOf(like, like, like, like)
        )
    }

    fun pendientes(): List<Ingreso> = todos().filter { !it.estaPagado() }.sortedBy { it.fecha }

    fun empresas(): List<String> {
        val cursor = readableDatabase.query(
            true,
            TABLA,
            arrayOf("empresa"),
            "empresa <> ''",
            null,
            null,
            null,
            "empresa ASC",
            null
        )
        return cursor.use {
            val resultado = mutableListOf<String>()
            while (it.moveToNext()) resultado.add(it.getString(0))
            resultado
        }
    }

    fun insertar(ingreso: Ingreso): Long = writableDatabase.insert(TABLA, null, valores(ingreso))

    fun insertarConId(ingreso: Ingreso): Long = writableDatabase.insert(
        TABLA,
        null,
        valores(ingreso).apply { put("_id", ingreso.id) }
    )

    fun actualizar(ingreso: Ingreso): Int = writableDatabase.update(
        TABLA,
        valores(ingreso),
        "_id = ?",
        arrayOf(ingreso.id.toString())
    )

    fun eliminar(id: Long) {
        writableDatabase.delete(TABLA, "_id = ?", arrayOf(id.toString()))
    }

    fun reemplazarTodo(ingresos: List<Ingreso>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLA, null, null)
            ingresos.forEach { db.insertOrThrow(TABLA, null, valores(it)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Sustituye servicios y facturas en una sola transacción: si algo falla, no se
     * aplica ninguna de las dos tablas y la base queda como estaba.
     */
    fun reemplazarTodoYFacturas(ingresos: List<Ingreso>, facturas: List<Factura>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLA, null, null)
            ingresos.forEach { db.insertOrThrow(TABLA, null, valores(it)) }
            db.delete(TABLA_FACTURAS, null, null)
            idsUnicosFacturas(facturas).forEach {
                db.insertOrThrow(TABLA_FACTURAS, null, valoresFactura(it))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun abonar(id: Long, monto: Double) {
        val db = writableDatabase
        db.execSQL(
            "UPDATE $TABLA SET abonado = MIN(monto, abonado + ?) WHERE _id = ?",
            arrayOf<Any>(monto, id)
        )
    }

    fun facturas(): List<Factura> {
        val cursor = readableDatabase.query(
            TABLA_FACTURAS,
            arrayOf("_id", "uri", "nombre", "tipo", "creado", "archivo", "tamano"),
            null,
            null,
            null,
            null,
            "_id DESC"
        )
        return cursor.use {
            val resultado = mutableListOf<Factura>()
            while (it.moveToNext()) {
                resultado.add(
                    Factura(
                        id = it.getLong(0),
                        uri = it.getString(1),
                        nombre = it.getString(2),
                        tipo = it.getString(3),
                        creado = it.getLong(4),
                        archivo = it.getString(5).orEmpty(),
                        tamano = it.getLong(6)
                    )
                )
            }
            resultado
        }
    }

    fun insertarFactura(factura: Factura): Long = writableDatabase.insert(
        TABLA_FACTURAS,
        null,
        valoresFactura(factura)
    )

    fun actualizarFactura(factura: Factura): Int = writableDatabase.update(
        TABLA_FACTURAS,
        valoresFactura(factura),
        "_id = ?",
        arrayOf(factura.id.toString())
    )

    fun eliminarFactura(id: Long) {
        writableDatabase.delete(TABLA_FACTURAS, "_id = ?", arrayOf(id.toString()))
    }

    fun reemplazarFacturas(facturas: List<Factura>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLA_FACTURAS, null, null)
            idsUnicosFacturas(facturas).forEach {
                db.insertOrThrow(TABLA_FACTURAS, null, valoresFactura(it))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Una factura repetida con el mismo _id haría que insert() devolviera -1 y la fila
     * se perdiera en silencio; se le asigna un id libre conservando la primera aparición.
     */
    private fun idsUnicosFacturas(facturas: List<Factura>): List<Factura> {
        val usados = mutableSetOf<Long>()
        var siguiente = (facturas.maxOfOrNull { it.id } ?: 0L) + 1L
        return facturas.map { factura ->
            if (factura.id > 0 && usados.add(factura.id)) {
                factura
            } else {
                while (!usados.add(siguiente)) siguiente++
                factura.copy(id = siguiente).also { siguiente++ }
            }
        }
    }

    private fun valoresFactura(factura: Factura): ContentValues = ContentValues().apply {
        if (factura.id > 0) put("_id", factura.id)
        put("uri", factura.uri)
        put("nombre", factura.nombre)
        put("tipo", factura.tipo)
        put("creado", factura.creado)
        put("archivo", factura.archivo)
        put("tamano", factura.tamano)
    }

    private fun crearTablaFacturas(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLA_FACTURAS (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT NOT NULL,
                nombre TEXT NOT NULL DEFAULT '',
                tipo TEXT NOT NULL DEFAULT '',
                creado INTEGER NOT NULL DEFAULT 0,
                archivo TEXT NOT NULL DEFAULT '',
                tamano INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_facturas_creado ON $TABLA_FACTURAS(creado)")
    }

    private fun migrarFacturas(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            val cursor = db.query(
                TABLA,
                arrayOf("fotos"),
                "fotos <> ''",
                null,
                null,
                null,
                null
            )
            cursor.use {
                while (it.moveToNext()) {
                    it.getString(0).orEmpty().split("|")
                        .filter { guardado -> guardado.isNotBlank() }
                        .forEach { guardado ->
                            val uri = Uri.parse(guardado)
                            val nombre = uri.lastPathSegment
                                ?.substringAfterLast('/')
                                ?.takeIf { texto -> texto.isNotBlank() }
                                .orEmpty()
                            db.insert(TABLA_FACTURAS, null, ContentValues().apply {
                                put("uri", guardado)
                                put("nombre", nombre)
                                put("tipo", "")
                                put("creado", System.currentTimeMillis())
                            })
                        }
                }
            }
            db.execSQL("UPDATE $TABLA SET fotos = '' WHERE fotos <> ''")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun consultar(where: String?, args: Array<String>?): List<Ingreso> {
        val cursor = readableDatabase.query(
            TABLA,
            null,
            where,
            args,
            null,
            null,
            "fecha DESC, _id DESC"
        )
        return cursor.use {
            val resultado = mutableListOf<Ingreso>()
            while (it.moveToNext()) {
                resultado.add(
                    Ingreso(
                        id = it.getLong(it.getColumnIndexOrThrow("_id")),
                        nombre = it.getString(it.getColumnIndexOrThrow("nombre")),
                        empresa = it.getString(it.getColumnIndexOrThrow("empresa")),
                        tipo = it.getString(it.getColumnIndexOrThrow("tipo")),
                        fecha = it.getString(it.getColumnIndexOrThrow("fecha")),
                        monto = it.getDouble(it.getColumnIndexOrThrow("monto")),
                        abonado = it.getDouble(it.getColumnIndexOrThrow("abonado")),
                        notas = it.getString(it.getColumnIndexOrThrow("notas")),
                        horaMin = it.getInt(it.getColumnIndexOrThrow("hora_min")),
                        telefono = it.getString(it.getColumnIndexOrThrow("telefono")),
                        preservacion = it.getString(it.getColumnIndexOrThrow("preservacion")),
                        tanatologo = it.getString(it.getColumnIndexOrThrow("tanatologo")),
                        pickup = it.getString(it.getColumnIndexOrThrow("pickup")),
                        destino = it.getString(it.getColumnIndexOrThrow("destino")),
                        reconstruccion = it.getInt(it.getColumnIndexOrThrow("reconstruccion")) != 0,
                        protesis = it.getInt(it.getColumnIndexOrThrow("protesis")) != 0,
                        costo = it.getDouble(it.getColumnIndexOrThrow("costo")),
                        fotos = it.getString(it.getColumnIndexOrThrow("fotos"))
                    )
                )
            }
            resultado
        }
    }

    private fun valores(ingreso: Ingreso): ContentValues = ContentValues().apply {
        put("nombre", ingreso.nombre)
        put("empresa", ingreso.empresa)
        put("tipo", ingreso.tipo)
        put("fecha", ingreso.fecha)
        put("monto", ingreso.monto)
        put("abonado", ingreso.abonado)
        put("notas", ingreso.notas)
        put("hora_min", ingreso.horaMin)
        put("telefono", ingreso.telefono)
        put("preservacion", ingreso.preservacion)
        put("tanatologo", ingreso.tanatologo)
        put("pickup", ingreso.pickup)
        put("destino", ingreso.destino)
        put("reconstruccion", if (ingreso.reconstruccion) 1 else 0)
        put("protesis", if (ingreso.protesis) 1 else 0)
        put("costo", ingreso.costo)
        put("fotos", ingreso.fotos)
    }

    private fun crearIndices(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ingresos_fecha ON $TABLA(fecha)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ingresos_nombre ON $TABLA(nombre)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ingresos_empresa ON $TABLA(empresa)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ingresos_tipo ON $TABLA(tipo)")
    }

    companion object {
        private const val NOMBRE = "ingresos_funerarios.db"
        private const val VERSION = 7
        private const val TABLA = "ingresos"
        private const val TABLA_FACTURAS = "facturas"
    }
}


