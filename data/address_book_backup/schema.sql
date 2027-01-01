-- Esquema de address_book para MySQL 9 (utf8mb4). Cargar antes que data.sql.
-- ATENCIÓN: borra y vuelve a crear las tablas contacto y usuario.

CREATE DATABASE IF NOT EXISTS `address_book` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE `address_book`;

DROP TABLE IF EXISTS `contacto`;
DROP TABLE IF EXISTS `usuario`;

CREATE TABLE `usuario` (
  `usu_id` int NOT NULL AUTO_INCREMENT,
  `usu_usuario` varchar(41) NOT NULL,
  `usu_password` varchar(100) NOT NULL,
  `usu_role` enum('USER','ADMIN') DEFAULT 'USER',
  `last_login` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`usu_id`),
  UNIQUE KEY `usu_usuario_UNIQUE` (`usu_usuario`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `contacto` (
  `con_id` int NOT NULL AUTO_INCREMENT,
  `con_codigo` varchar(12) NOT NULL,
  `con_nombres` varchar(250) NOT NULL,
  `con_telefono` varchar(9) DEFAULT NULL,
  `con_avatar` mediumblob,
  `con_email` varchar(50) DEFAULT NULL,
  `con_cumpleanos` date DEFAULT NULL,
  `usu_id` int NOT NULL,
  PRIMARY KEY (`con_id`),
  UNIQUE KEY `con_codigo_UNIQUE` (`con_codigo`),
  UNIQUE KEY `con_email_UNIQUE` (`usu_id`, `con_email`),
  KEY `fk_contacto_usuario` (`usu_id`),
  CONSTRAINT `fk_contacto_usuario` FOREIGN KEY (`usu_id`) REFERENCES `usuario` (`usu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
