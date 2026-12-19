# Paso 1: Usar una imagen oficial que ya traiga Java 21 y Maven preinstalados
FROM maven:3.9.6-eclipse-temurin-21-jammy AS build

# Paso 2: Crear el directorio de la aplicación
WORKDIR /app

# Paso 3: Copiar únicamente el archivo de configuración de dependencias
COPY pom.xml .

# Paso 4: Descargar las librerías en caché para acelerar futuros despliegues
RUN mvn dependency:go-offline -B

# Paso 5: Copiar el código fuente del backend
COPY src ./src

# Paso 6: Compilar el binario saltándose los tests para ahorrar RAM en la nube
RUN mvn clean package -DskipTests

# Paso 7: Exponer el puerto de comunicación de la API
EXPOSE 8080

# Paso 8: Comando definitivo para levantar tu API de SOTRANSCO
CMD ["java", "-jar", "target/sotransco-telemetria-api.jar"]
