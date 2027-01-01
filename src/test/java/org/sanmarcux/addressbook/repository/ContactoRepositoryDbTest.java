package org.sanmarcux.addressbook.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sanmarcux.addressbook.domain.Contacto;
import org.sanmarcux.addressbook.domain.Usuario;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Prueba de integración de la capa de persistencia contra un MySQL 9 real (Testcontainers), creado con
 * los scripts de {@code data/} y usado con la cuenta de la aplicación: si a la cuenta le falta un
 * permiso o el backup no carga en MySQL 9, falla aquí. Una prueba recorre además la aplicación completa
 * (login, listado, alta, edición y borrado). Se omite si Docker no está disponible.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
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

    @Autowired
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM contacto");
        // 3 contactos del admin (1) y 2 de cesardl (2), los usuarios de data.sql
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

        assertArrayEquals(new byte[]{1, 2, 3, 4}, repository.findById(id).orElseThrow().getConAvatar());

        Contacto edit = repository.findById(id).orElseThrow();
        edit.setConNombres("Editado");
        repository.actualizar(edit);
        assertEquals("Editado", repository.findById(id).orElseThrow().getConNombres());

        repository.eliminar(id);
        assertTrue(repository.findById(id).isEmpty());
    }

    /** Los hashes de data.sql corresponden a las contraseñas que da el README. */
    @Test
    void seededUsersCanLogIn() throws Exception {
        mvc.perform(formLogin().user("admin").password("4dm1n")).andExpect(authenticated().withRoles("ADMIN"));
        mvc.perform(formLogin().user("cesardl").password("123456")).andExpect(authenticated().withRoles("USER")
                // El hash no se queda en la sesión.
                .withAuthentication(a -> assertNull(((UserDetails) a.getPrincipal()).getPassword())));
        mvc.perform(formLogin().user("admin").password("123456")).andExpect(unauthenticated());
        mvc.perform(formLogin().user("nadie").password("123456")).andExpect(unauthenticated());
    }

    /** La aplicación completa, como la usa el navegador: login, listado, alta, edición y borrado. */
    @Test
    void userManagesOnlyOwnContacts() throws Exception {
        mvc.perform(get("/contactos")).andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user("cesardl").password("wrong")).andExpect(redirectedUrl("/login?error"));
        MockHttpSession session = (MockHttpSession) mvc.perform(formLogin().user("cesardl").password("123456"))
                .andExpect(redirectedUrl("/contactos")).andReturn().getRequest().getSession();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM usuario WHERE usu_id = 2"
                + " AND last_login BETWEEN NOW() - INTERVAL 1 MINUTE AND NOW()", Integer.class));

        mvc.perform(get("/contactos/data").session(session).param("order[0][column]", "2").param("order[0][dir]", "desc"))
                .andExpect(jsonPath("$.recordsTotal").value(2))
                .andExpect(jsonPath("$.data[0].nombres").value("Beto Ruiz"))
                .andExpect(jsonPath("$.data[1].email").value("ana@x.com"));
        mvc.perform(get("/contactos/data").session(session).param("start", "abc")).andExpect(status().isBadRequest());

        byte[] foto = {1, 2, 3};
        mvc.perform(multipart("/contactos").file("avatarFile", foto).session(session).with(csrf())
                .param("conCodigo", "N1").param("conNombres", "Nuevo")).andExpect(redirectedUrl("/contactos"));
        int id = idOf("N1");
        // Editar sin subir otra foto conserva la que había.
        mvc.perform(multipart("/contactos").session(session).with(csrf()).param("conId", String.valueOf(id))
                .param("conCodigo", "N1").param("conNombres", "Editado")).andExpect(redirectedUrl("/contactos"));
        assertEquals("Editado", repository.findById(id).orElseThrow().getConNombres());
        mvc.perform(get("/contactos/{id}/avatar", id).session(session)).andExpect(content().bytes(foto));
        // Una foto nueva gana aunque también se pida quitar la actual, y el navegador la ve enseguida.
        byte[] otra = {4, 5};
        mvc.perform(multipart("/contactos").file("avatarFile", otra).session(session).with(csrf())
                .param("conId", String.valueOf(id)).param("conCodigo", "N1").param("conNombres", "Editado")
                .param("quitarAvatar", "true")).andExpect(redirectedUrl("/contactos"));
        String etag = mvc.perform(get("/contactos/{id}/avatar", id).session(session))
                .andExpect(content().bytes(otra)).andExpect(header().string("Cache-Control", "no-cache, private"))
                .andReturn().getResponse().getHeader("ETag");
        mvc.perform(get("/contactos/{id}/avatar", id).session(session).header("If-None-Match", etag))
                .andExpect(status().isNotModified());
        // Sin foto, la imagen por defecto.
        mvc.perform(get("/contactos/{id}/avatar", idOf("U1")).session(session))
                .andExpect(content().contentType("image/png"));

        mvc.perform(post("/contactos/{id}/eliminar", id).session(session).with(csrf()))
                .andExpect(redirectedUrl("/contactos"));
        assertTrue(repository.findById(id).isEmpty());

        int ajeno = idOf("A0");
        mvc.perform(get("/contactos/{id}/avatar", ajeno).session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/contactos/{id}/eliminar", ajeno).session(session).with(csrf()))
                .andExpect(status().isForbidden());
        assertTrue(repository.findById(ajeno).isPresent());
    }

    /** Un e-mail o código repetido vuelve al formulario. El e-mail sólo cuenta entre los contactos propios. */
    @Test
    void duplicatesGoBackToTheForm() throws Exception {
        jdbc.update("UPDATE contacto SET con_email = 'admin@x.com' WHERE con_codigo = 'A0'");
        MockHttpSession session = (MockHttpSession) mvc.perform(formLogin().user("cesardl").password("123456"))
                .andReturn().getRequest().getSession();

        mvc.perform(multipart("/contactos").session(session).with(csrf()).param("conCodigo", "N1")
                .param("conNombres", "Nuevo").param("conEmail", "admin@x.com")).andExpect(redirectedUrl("/contactos"));
        mvc.perform(multipart("/contactos").session(session).with(csrf()).param("conCodigo", "N2")
                        .param("conNombres", "Otra Ana").param("conEmail", "ana@x.com"))
                .andExpect(model().attributeHasFieldErrors("contacto", "conEmail"))
                .andExpect(content().string(containsString("Otra Ana")))
                .andExpect(content().string(not(containsString("elígela otra vez"))));
        // El navegador no conserva la foto elegida: el formulario lo avisa. "Quitar avatar" sigue marcado.
        mvc.perform(multipart("/contactos").file("avatarFile", new byte[]{1}).session(session).with(csrf())
                        .param("conId", String.valueOf(idOf("U2"))).param("conCodigo", "U2")
                        .param("conNombres", "Beto Ruiz").param("conEmail", "ana@x.com").param("quitarAvatar", "true"))
                .andExpect(content().string(containsString("elígela otra vez")))
                .andExpect(content().string(containsString("checked=\"checked\"")));
        mvc.perform(multipart("/contactos").session(session).with(csrf()).param("conCodigo", "U1")
                        .param("conNombres", "Otra Ana"))
                .andExpect(model().attributeHasFieldErrors("contacto", "conCodigo"))
                .andExpect(content().string(not(containsString("value=\"U1\""))));
    }

    private int idOf(String codigo) {
        return jdbc.queryForObject("SELECT con_id FROM contacto WHERE con_codigo = ?", Integer.class, codigo);
    }
}
