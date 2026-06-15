# Librerías locales (offline build)

JARs de terceros empaquetados en el proyecto. El build con `mvn -o` no consulta Maven Central.

| JAR | Versión |
|-----|---------|
| subethasmtp | 3.1.7 |
| javax.mail | 1.6.2 |
| activation | 1.1.1 |
| slf4j-api | 1.7.36 |
| slf4j-simple | 1.7.36 |

Para refrescar desde red (opcional):

```bash
./scripts/vendor-libs.sh
```
