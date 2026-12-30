-- Cuenta propia de la aplicación. Se ejecuta una sola vez, como root, después de schema.sql.
--
-- Reemplazar CHANGE_ME por el valor de DB_PASSWORD del archivo .env (el README tiene el comando que
-- lo hace). Nunca escribir la contraseña real aquí: este archivo está en git.
--
-- REQUIRE SSL: el servidor rechaza a esta cuenta si la conexión no está cifrada.
-- Sólo lee y escribe filas de address_book: no puede crear, alterar ni borrar tablas.
-- (En un GRANT, _ es un comodín; \_ lo limita a esa base de datos.)

CREATE USER 'addressbook'@'%' IDENTIFIED BY 'CHANGE_ME' REQUIRE SSL;

GRANT SELECT, INSERT, UPDATE, DELETE ON `address\_book`.* TO 'addressbook'@'%';
