package org.sanmarcux.addressbook.repository;

import org.sanmarcux.addressbook.domain.Contacto;
import org.sanmarcux.addressbook.domain.Usuario;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Repository
public class ContactoRepository {

    /** Columnas ordenables permitidas (whitelist para evitar inyección en el ORDER BY). */
    private static final List<String> SORTABLE = List.of(
            "con_codigo", "con_nombres", "con_telefono", "con_email", "con_cumpleanos");

    private static final String COLS =
            "con_id, con_codigo, con_nombres, con_telefono, con_email, con_cumpleanos, usu_id";

    private final JdbcTemplate jdbc;

    public ContactoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Por nombre de columna (con_id -> conId); sin con_avatar en el SELECT, el avatar queda null. */
    private static final RowMapper<Contacto> MAPPER = BeanPropertyRowMapper.newInstance(Contacto.class);

    // ---------- Server-side DataTables ----------

    /** Total de contactos visibles para el usuario (ADMIN ve todos). */
    public long countVisible(final int usuId, final Usuario.Role role) {
        return countFiltered(usuId, role, null);
    }

    /** Total tras aplicar el filtro de búsqueda. */
    public long countFiltered(final int usuId, final Usuario.Role role, final String search) {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT COUNT(*) FROM contacto" + where(usuId, role, search, args);
        return jdbc.queryForObject(sql, Long.class, args.toArray());
    }

    /** Página de resultados para el listado / autocomplete. */
    public List<Contacto> findPage(final int usuId, final Usuario.Role role, final String search,
                                   final int start, final int length,
                                   final String orderColumn, final boolean asc) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT ").append(COLS).append(" FROM contacto")
                .append(where(usuId, role, search, args));

        String col = SORTABLE.contains(orderColumn) ? orderColumn : "con_id";
        // con_id desempata: sin él, una fila puede repetirse o faltar al cambiar de página.
        sql.append(" ORDER BY ").append(col).append(asc ? " ASC" : " DESC").append(", con_id");
        sql.append(" LIMIT ? OFFSET ?");
        args.add(length);
        args.add(Math.max(start, 0));

        return jdbc.query(sql.toString(), MAPPER, args.toArray());
    }

    /** Construye la condición WHERE combinando filtro por rol y término de búsqueda. */
    private String where(final int usuId, final Usuario.Role role,
                         final String search, final List<Object> args) {
        List<String> conditions = new ArrayList<>();

        if (role != Usuario.Role.ADMIN) {
            conditions.add("usu_id = ?");
            args.add(usuId);
        }
        if (search != null && !search.isBlank()) {
            conditions.add("(con_nombres LIKE ? OR con_email LIKE ? OR con_codigo LIKE ? OR con_telefono LIKE ?)");
            String like = "%" + search.trim() + "%";
            args.addAll(List.of(like, like, like, like));
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    // ---------- CRUD ----------

    public Optional<Contacto> findById(final int idContacto) {
        String sql = "SELECT " + COLS + ", con_avatar FROM contacto WHERE con_id = ?";
        return jdbc.query(sql, MAPPER, idContacto).stream().findFirst();
    }

    /**
     * Genera un código corto único para un nuevo contacto.
     * Reemplaza la función almacenada {@code sp_genera_codigo()} de MySQL por lógica en Java.
     */
    public String generarCodigo() {
        for (int attempt = 0; attempt < 50; attempt++) {
            String codigo = String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM contacto WHERE con_codigo = ?", Integer.class, codigo);
            if (count != null && count == 0) {
                return codigo;
            }
        }
        // Fallback improbable: usa una porción de nanotiempo.
        return String.valueOf(System.nanoTime() % 100000);
    }

    public void insertar(final Contacto c) {
        jdbc.update("INSERT INTO contacto(con_codigo, con_nombres, con_telefono, con_avatar, "
                        + "con_email, con_cumpleanos, usu_id) VALUES(?, ?, ?, ?, ?, ?, ?)",
                c.getConCodigo(), c.getConNombres(), emptyToNull(c.getConTelefono()), c.getConAvatar(),
                emptyToNull(c.getConEmail()), c.getConCumpleanos(), c.getUsuId());
    }

    public void actualizar(final Contacto c) {
        jdbc.update("UPDATE contacto SET con_codigo = ?, con_nombres = ?, con_telefono = ?, "
                        + "con_avatar = ?, con_email = ?, con_cumpleanos = ? WHERE con_id = ?",
                c.getConCodigo(), c.getConNombres(), emptyToNull(c.getConTelefono()), c.getConAvatar(),
                emptyToNull(c.getConEmail()), c.getConCumpleanos(), c.getConId());
    }

    public void eliminar(final int idContacto) {
        jdbc.update("DELETE FROM contacto WHERE con_id = ?", idContacto);
    }

    private static String emptyToNull(final String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
