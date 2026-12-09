# 构建阶段使用 Maven 与 JDK 17，确保和本地项目版本一致。
FROM maven:3.9-eclipse-temurin-17 AS build

# 固定工作目录，后续 Maven 命令都在该目录执行。
WORKDIR /app

# 复制全部后端源码和 POM，确保 Maven Reactor 内模块依赖可解析。
COPY . .

# 跳过测试打包可执行 Spring Boot JAR，测试在宿主机 CI 中单独执行。
RUN mvn -B -DskipTests package

# 认证服务运行阶段只保留 JRE，减小镜像体积。
FROM eclipse-temurin:17-jre AS auth

# 运行目录与应用 JAR 路径保持一致。
WORKDIR /app

# 复制认证服务产物，并重命名为统一名称。
COPY --from=build /app/campus-platform/campus-auth/target/campus-auth-0.0.1-SNAPSHOT.jar /app/app.jar

# 暴露认证服务端口，便于 Compose 映射和排查。
EXPOSE 9002

# 使用环境变量追加 JVM 参数，容器启动时可以调整内存。
ENTRYPOINT ["sh", "-c", "java -Duser.timezone=Asia/Shanghai $JAVA_OPTS -jar /app/app.jar"]

# 任务服务运行阶段只保留 JRE。
FROM eclipse-temurin:17-jre AS task

# 设置任务服务容器工作目录。
WORKDIR /app

# 复制任务服务产物。
COPY --from=build /app/campus-platform/campus-task/target/campus-task-0.0.1-SNAPSHOT.jar /app/app.jar

# 暴露任务服务端口。
EXPOSE 9003

# 使用统一入口启动任务服务。
ENTRYPOINT ["sh", "-c", "java -Duser.timezone=Asia/Shanghai $JAVA_OPTS -jar /app/app.jar"]

# 集市服务运行阶段只保留 JRE。
FROM eclipse-temurin:17-jre AS market

# 设置集市服务容器工作目录。
WORKDIR /app

# 复制集市服务产物。
COPY --from=build /app/campus-platform/campus-market/target/campus-market-0.0.1-SNAPSHOT.jar /app/app.jar

# 暴露集市服务端口。
EXPOSE 9001

# 使用统一入口启动集市服务。
ENTRYPOINT ["sh", "-c", "java -Duser.timezone=Asia/Shanghai $JAVA_OPTS -jar /app/app.jar"]

# Gateway 运行阶段只保留 JRE。
FROM eclipse-temurin:17-jre AS gateway

# 设置网关容器工作目录。
WORKDIR /app

# 复制 Gateway 产物。
COPY --from=build /app/gateway/target/gateway-0.0.1-SNAPSHOT.jar /app/app.jar

# 暴露网关端口。
EXPOSE 9000

# 使用统一入口启动 Gateway。
ENTRYPOINT ["sh", "-c", "java -Duser.timezone=Asia/Shanghai $JAVA_OPTS -jar /app/app.jar"]
