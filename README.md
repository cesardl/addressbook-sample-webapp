Address Book
============

[![Build](https://github.com/cesardl/addressbook-sample-webapp/actions/workflows/build.yml/badge.svg)](https://github.com/cesardl/addressbook-sample-webapp/actions/workflows/build.yml)
[![Quality Gate](https://sonarcloud.io/api/project_badges/measure?project=org.sanmarcux.samples.address-book&metric=alert_status)](https://sonarcloud.io/dashboard?id=org.sanmarcux.samples.address-book)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=org.sanmarcux.samples.address-book&metric=coverage)](https://sonarcloud.io/component_measures?id=org.sanmarcux.samples.address-book&metric=coverage)

AddressBook es un proyecto de ejemplo que realicé allá por el año 2010. En su origen fueron
dos proyectos NetBeans (Java 6) con **JSF** y frontends **RichFaces** e **IceFaces**, luego
refactorizados a un build multimódulo con Maven.

Esta versión moderniza el stack a **Spring Boot 4.2 (Java 21)** con un único módulo:

- **Spring MVC + Thymeleaf** para las vistas (server-side rendering).
- **Bootstrap 5 + jQuery + DataTables** (procesamiento del lado servidor) para el listado.
- **JdbcTemplate** para la persistencia (sin ORM), sobre **MySQL 9**, siempre con TLS.
- **Spring Security** con login por formulario y las contraseñas guardadas como hash **bcrypt**.

Contiene un CRUD de contactos asociado al usuario logueado, con autocompletar/búsqueda,
avatares almacenados en la base de datos (BLOB) y control de acceso por rol
(ADMIN ve todos los contactos, USER sólo los suyos).

> La generación de reportes PDF con JasperReports de la versión original fue retirada.

## Requisitos

- JDK 21
- Maven 3.9+
- Docker (para MySQL, para las pruebas y para el contenedor de la aplicación)

## Base de datos

La aplicación usa MySQL 9 (`mysql:9.7.4.1`, la misma versión que las pruebas) en `localhost:3314`, con
una cuenta propia. Los comandos son para Git Bash o Linux, desde la carpeta del proyecto.

1. Levantar MySQL, si todavía no hay uno:

   ```sh
   docker run --name mysql-v9 -p 127.0.0.1:3314:3306 --restart on-failure \
     -e MYSQL_ROOT_PASSWORD="$(openssl rand -hex 24)" -e TZ=America/Lima \
     -d mysql:9.7.4.1 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
   ```

2. Cargar el esquema y los datos de ejemplo, en este orden. **`schema.sql` borra y vuelve a crear las
   tablas** de `address_book`:

   ```sh
   docker exec -i mysql-v9 sh -c 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysql -uroot' < data/address_book_backup/schema.sql
   docker exec -i mysql-v9 sh -c 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysql -uroot' < data/address_book_backup/data.sql
   ```

3. Crear la cuenta de la aplicación, con una contraseña nueva guardada en `.env`:

   ```sh
   sed "s/^DB_PASSWORD=.*/DB_PASSWORD=$(openssl rand -hex 24)/" .env.example > .env
   . ./.env
   sed "s/CHANGE_ME'/$DB_PASSWORD'/" data/user.sql | docker exec -i mysql-v9 sh -c 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysql -uroot'
   ```

Una base de datos creada antes no permite que dos usuarios tengan un contacto con el mismo e-mail. Para
cambiarlo sin perder datos, como root:

```sql
ALTER TABLE address_book.contacto
  DROP KEY con_email_UNIQUE, ADD UNIQUE KEY con_email_UNIQUE (usu_id, con_email);
```

### Seguridad de la conexión

- La cuenta `addressbook` sólo puede leer y escribir filas de `address_book` (`SELECT`, `INSERT`,
  `UPDATE`, `DELETE`). No puede cambiar tablas ni ver otras bases de datos.
- Todo va cifrado, y lo exigen los dos lados: la URL JDBC usa `sslMode=REQUIRED`, y la cuenta tiene
  `REQUIRE SSL`, así que MySQL la rechaza sin TLS. No hay nada que configurar: MySQL crea su propio
  certificado la primera vez que arranca.
- `REQUIRED` cifra, pero no comprueba de quién es el certificado. Alcanza cuando la base de datos está en
  la misma computadora; una en otro lugar necesita `VERIFY_IDENTITY` y su certificado de CA.
- La contraseña está sólo en `.env`, que git ignora. Sin ella la aplicación no arranca.

### Archivos de `data/`

| Archivo | Contenido |
|---|---|
| `address_book_backup/schema.sql` | Esquema para MySQL 9 (`utf8mb4`) |
| `address_book_backup/data.sql` | 30 contactos de ejemplo, con sus avatares, y los 2 usuarios |
| `user.sql` | Cuenta de la aplicación |
| `address_book_backup/routines.sql` | Función `sp_genera_codigo()`. La aplicación ya no la usa: no hace falta cargarla |
| `address_book_full_mysql57.sql` | Backup original de MySQL 5.7, como referencia. Sus hashes de contraseñas ya no sirven |

Para volver a generar `data.sql` (`--hex-blob` es necesario para exportar bien los avatares, y
`--set-gtid-purged=OFF` para poder cargarlo de nuevo en el mismo servidor):

```sh
docker exec mysql-v9 sh -c 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysqldump -uroot --no-create-info --hex-blob --set-gtid-purged=OFF -B address_book' > data/address_book_backup/data.sql
```

### Generar un dataset grande (~30k contactos)

Para reproducir el escenario de performance que motivó la paginación del lado servidor de
DataTables, aproveché la base de datos de ejemplo **_Employees_** e inserté cerca de 30k
registros como contactos.

Primero, los usuarios a partir de otra tabla de ejemplo, todos con la contraseña de `cesardl`:

```sql
insert into address_book.usuario(usu_usuario, usu_password)
select p.`name`, u.usu_password
from crud.tbl_person p join address_book.usuario u on u.usu_usuario = 'cesardl';
```

Luego, los contactos con emails y códigos aleatorios desde el schema _Employees_:

```sql
SET @random_chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789';
SET @char_length = LENGTH(@random_chars);

-- Configuration for random domains
SET @domains_list = '@latin.com,@llajoo.com,@email.com,@correito.com.ar,@employees.dev,@correo.com.mx';
SET @num_domains = 6;

insert into address_book.contacto(con_nombres, con_cumpleanos, con_email, usu_id, con_codigo)
select concat(first_name, ' ', last_name), birth_date,
	lower(concat(first_name, '.', last_name,
		FLOOR(1000 + (RAND() * 8999)),
		SUBSTRING_INDEX(SUBSTRING_INDEX(@domains_list, ',', 1 + FLOOR(RAND() * @num_domains)), ',', -1)
    )),
   (
        SELECT u.usu_id
        FROM `address_book`.usuario u
        ORDER BY RAND()
        LIMIT 1
    ),
	upper(SUBSTRING(REPLACE(UUID(), '-', ''), 1, 12))
from employees;
```

## Ejecutar

```sh
mvn spring-boot:run
```

La aplicación queda en `http://localhost:8287/`, en la raíz: no usa context path. Lee la contraseña de la
base de datos de `.env`, también desde el IDE.

### Con Docker

La imagen compila la aplicación, así que sólo necesita Docker:

```sh
docker build -t addressbook-sample-webapp:1.0.0 -t addressbook-sample-webapp:latest .
docker run -d --name addressbook-sample-webapp --env-file .env -p 127.0.0.1:8287:8080 addressbook-sample-webapp:1.0.0
```

Usa el mismo puerto que `mvn spring-boot:run`, así que sólo uno de los dos puede estar encendido. El
contenedor llega a MySQL por `host.docker.internal:3314`; para otra dirección, `-e SPRING_DATASOURCE_URL=...`.

### HTTPS

El puerto 8287 sólo está abierto en esta computadora. Los demás dispositivos entran por
`https://addressbook.lab.cesardl.dev`, a través de un gateway Nginx que está fuera de este repositorio. Ese
nombre sólo funciona dentro de una red privada de Tailscale.

Sirve cualquier otro proxy que envíe `Host` y `X-Forwarded-Proto`: con eso la aplicación
(`server.forward-headers-strategy=native`) sabe que la petición llegó por HTTPS y marca la cookie de sesión
como `Secure`.

Usuarios por defecto:

- `admin` / `4dm1n` (rol ADMIN)
- `cesardl` / `123456` (rol USER)

## Build y pruebas

```sh
mvn -B verify
```

Las pruebas de la capa web (MockMvc) corren siempre. Las de integración usan **Testcontainers (MySQL 9)** y
se omiten automáticamente si Docker no está disponible. Cargan los scripts de `data/` y se conectan por TLS
con la cuenta de `user.sql`, así que también comprueban el backup, sus contraseñas y los permisos. Una de
ellas recorre la aplicación completa: login, listado, alta, edición y borrado. No necesitan `.env`.

### CI y análisis de código

GitHub Actions (`.github/workflows/build.yml`) ejecuta `mvn clean verify` en cada push a `master` y en
cada pull request, y luego `mvn sonar:sonar` para enviar el análisis y la cobertura (JaCoCo) a SonarQube
Cloud. En los push a `master` también envía el árbol de dependencias, para que Dependabot revise las
transitivas. No hay despliegue automático: la aplicación corre en una computadora privada.

La configuración de Sonar está en `pom.xml` (propiedades `sonar.*`). El análisis necesita, una sola vez:

1. En SonarQube Cloud, un proyecto en la organización `cesardl-github` con la clave
   `org.sanmarcux.samples.address-book` y el *Automatic Analysis* apagado.
2. En GitHub, el secreto `SONAR_TOKEN` del repositorio. Sin él, el build corre pero se salta el análisis.

Para analizar desde tu computadora:

```sh
mvn clean verify sonar:sonar -Dsonar.token=<token de SonarQube Cloud>
mvn clean verify sonar:sonar -Dsonar.host.url=http://localhost:9000 -Dsonar.token=<token local>
```

## Nota sobre los passwords de los usuarios

La base de datos guarda sólo el hash **bcrypt** de cada contraseña. MySQL no sabe calcularlo, así que para
agregar un usuario hay que generar el hash aparte, por ejemplo con `htpasswd` de Apache, que pide la
contraseña y escribe `maria:$2y$10$...`:

```sh
htpasswd -nBC 10 maria
```

Lo que sigue a los dos puntos es el hash:

```sql
INSERT INTO usuario(usu_usuario, usu_password, usu_role) VALUES ('maria', '$2y$10$...', 'USER');
```

Las bases de datos anteriores tienen los hashes con el formato antiguo de MySQL (`*SHA1(SHA1(pwd))`), que la
aplicación ya no acepta: el login falla como si la contraseña estuviera mal. Hay que ampliar `usu_password`
a `varchar(100)`, como en `schema.sql`, y reemplazar cada hash.
