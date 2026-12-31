package org.sanmarcux.addressbook.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sanmarcux.addressbook.domain.Contacto;
import org.sanmarcux.addressbook.domain.Usuario;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Prueba de integración de la capa de persistencia contra un MySQL 9 real (Testcontainers), creado con
 * los scripts de {@code data/} y usado con la cuenta de la aplicación: si a la cuenta le falta un
 * permiso o el backup no carga en MySQL 9, falla aquí. Se omite si Docker no está disponible.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class ContactoRepositoryDbTest {

    // La versión del servidor local (mysql-v9). El servidor rechaza cualquier conexión sin TLS.
    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:9.7.4.1")
            .withDatabaseName("address_book")
            .withCommand(
                    "--character-set-server=utf8mb4",
                    "--collation-server=utf8mb4_unicode_ci",
                    "--require_secure_transport=ON")
            .withUrlParam("sslMode", "REQUIRED")
            // Datos en memoria: arranca antes y no deja nada en disco.
            .withTmpFs(Map.of("/var/lib/mysql", "rw"))
            // La imagen ejecuta estos scripts en orden alfabético; de ahí los prefijos.
            .withCopyFileToContainer(MountableFile.forHostPath("data/address_book_backup/schema.sql"),
                    "/docker-entrypoint-initdb.d/01-schema.sql")
            .withCopyFileToContainer(MountableFile.forHostPath("data/address_book_backup/data.sql"),
                    "/docker-entrypoint-initdb.d/02-data.sql")
            .withCopyFileToContainer(MountableFile.forHostPath("data/user.sql"),
                    "/docker-entrypoint-initdb.d/03-user.sql");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "addressbook");
        registry.add("spring.datasource.password", () -> "CHANGE_ME"); // la de data/user.sql
    }

    @Autowired
    private ContactoRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM contacto");
        jdbc.update("DELETE FROM usuario");
        jdbc.update("INSERT INTO usuario(usu_id, usu_usuario, usu_password, usu_role) VALUES (1,'admin','*x','ADMIN')");
        jdbc.update("INSERT INTO usuario(usu_id, usu_usuario, usu_password, usu_role) VALUES (2,'cesardl','*y','USER')");
        // 3 contactos del admin, 2 del usuario
        for (int i = 0; i < 3; i++) {
            jdbc.update("INSERT INTO contacto(con_codigo, con_nombres, usu_id) VALUES (?,?,1)",
                    "A" + i, "Admin Contact " + i);
        }
        jdbc.update("INSERT INTO contacto(con_codigo, con_nombres, con_email, usu_id) VALUES ('U1','Ana Lopez','ana@x.com',2)");
        jdbc.update("INSERT INTO contacto(con_codigo, con_nombres, usu_id) VALUES ('U2','Beto Ruiz',2)");
    }

    @Test
    void connectionIsEncrypted() {
        String cipher = jdbc.queryForObject("SHOW SESSION STATUS LIKE 'Ssl_cipher'",
                (rs, rowNum) -> rs.getString("Value"));
        assertNotNull(cipher);
        assertFalse(cipher.isBlank(), "la conexión no usa TLS");
    }

    @Test
    void accountCannotChangeTheSchema() {
        assertThrows(DataAccessException.class, () -> jdbc.execute("DROP TABLE contacto"));
        assertThrows(DataAccessException.class, () -> jdbc.execute("CREATE TABLE otra (id INT)"));
    }

    @Test
    void adminSeesAllUserSeesOwn() {
        assertEquals(5, repository.countVisible(1, Usuario.Role.ADMIN));
        assertEquals(2, repository.countVisible(2, Usuario.Role.USER));
    }

    @Test
    void searchFiltersByName() {
        assertEquals(1, repository.countFiltered(2, Usuario.Role.USER, "Ana"));
        List<Contacto> page = repository.findPage(2, Usuario.Role.USER, "Ana", 0, 10, "con_nombres", true);
        assertEquals(1, page.size());
        assertEquals("Ana Lopez", page.get(0).getConNombres());
    }

    @Test
    void userCannotSeeOthersViaSearch() {
        // "Admin" contacts belong to user 1; user 2 must not find them.
        assertEquals(0, repository.countFiltered(2, Usuario.Role.USER, "Admin"));
    }

    @Test
    void generarCodigoIsUnique() {
        String code = repository.generarCodigo();
        assertNotNull(code);
        assertEquals(0, (int) jdbc.queryForObject(
                "SELECT COUNT(*) FROM contacto WHERE con_codigo = ?", Integer.class, code));
    }

    @Test
    void crudRoundTripWithAvatar() {
        Contacto c = new Contacto();
        c.setConCodigo("Z9");
        c.setConNombres("Nuevo Contacto");
        c.setConEmail("nuevo@x.com");
        c.setUsuId(2);
        c.setConCumpleanos(LocalDate.of(1990, 2, 28));
        c.setConAvatar(new byte[]{1, 2, 3, 4});
        repository.insertar(c);

        List<Contacto> found = repository.findPage(2, Usuario.Role.USER, "Nuevo", 0, 10, "con_id", true);
        assertEquals(1, found.size());
        assertEquals(LocalDate.of(1990, 2, 28), found.get(0).getConCumpleanos());
        int id = found.get(0).getConId();

        assertArrayEquals(new byte[]{1, 2, 3, 4}, repository.findAvatar(id));

        Contacto edit = repository.findById(id).orElseThrow();
        edit.setConNombres("Editado");
        repository.actualizar(edit);
        assertEquals("Editado", repository.findById(id).orElseThrow().getConNombres());

        repository.eliminar(id);
        assertTrue(repository.findById(id).isEmpty());
    }
}
