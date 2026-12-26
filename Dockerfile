FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN mvn --batch-mode --no-transfer-progress verify
# The knowledge comes from this SmartMenus commit. Change it for a new release, after checking knowledge/guide.md.
ARG SMARTMENUS_COMMIT=b9933f87b6548667cf27ad585728a3403f1f5c7a
COPY knowledge knowledge
COPY scripts scripts
RUN mkdir /smartmenus \
    && curl -fsSL "https://codeload.github.com/OreoStudios/SmartMenus-V2/tar.gz/$SMARTMENUS_COMMIT" -o /tmp/smartmenus.tar.gz \
    && tar -xzf /tmp/smartmenus.tar.gz --strip-components=1 -C /smartmenus \
    && bash scripts/index.sh /smartmenus \
    && test -s data/knowledge.jsonl.gz && test -s data/code.jsonl.gz

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/simon-0.1.0-SNAPSHOT.jar /app/simon.jar
COPY --from=build /build/data /app/data
# A new volume mounted here takes over this owner, so the unprivileged user can write to it.
RUN mkdir -p /app/data/menus && chown -R 10001:10001 /app/data
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/simon.jar"]
