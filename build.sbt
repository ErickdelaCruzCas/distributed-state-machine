ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := "3.3.1"
ThisBuild / organization := "io.statespace"

// Compiler options
ThisBuild / scalacOptions ++= Seq(
  "-deprecation",
  "-feature",
  "-unchecked",
  "-Xfatal-warnings",
  "-language:postfixOps"
)

// Dependency versions
val zioVersion = "2.0.19"
val ironVersion = "2.3.0"
val scalaCheckVersion = "1.17.0"
val zioJdbcVersion = "0.1.2"
val postgresVersion = "42.7.1"

lazy val root = (project in file("."))
  .aggregate(domain, effects, persistence, workflowEngine)
  .settings(
    name := "distributed-state-machine"
  )

lazy val domain = (project in file("domain"))
  .settings(
    name := "domain",
    libraryDependencies ++= Seq(
      // Refined types for compile-time validation (Scala 3)
      "io.github.iltotore" %% "iron" % ironVersion,
      "io.github.iltotore" %% "iron-zio" % ironVersion,

      // Testing
      "dev.zio" %% "zio-test" % zioVersion % Test,
      "dev.zio" %% "zio-test-sbt" % zioVersion % Test,
      "dev.zio" %% "zio-test-scalacheck" % zioVersion % Test,
      "org.scalacheck" %% "scalacheck" % scalaCheckVersion % Test
    ),
    testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework")
  )

lazy val effects = (project in file("effects"))
  .dependsOn(domain)
  .settings(
    name := "effects",
    libraryDependencies ++= Seq(
      "dev.zio" %% "zio" % zioVersion,
      "dev.zio" %% "zio-test" % zioVersion % Test,
      "dev.zio" %% "zio-test-sbt" % zioVersion % Test
    ),
    testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework")
  )

lazy val persistence = (project in file("persistence"))
  .dependsOn(domain, effects)
  .settings(
    name := "persistence",
    libraryDependencies ++= Seq(
      // ZIO
      "dev.zio" %% "zio" % zioVersion,
      "dev.zio" %% "zio-streams" % zioVersion,

      // Database
      "dev.zio" %% "zio-jdbc" % zioJdbcVersion,
      "org.postgresql" % "postgresql" % postgresVersion,

      // Testing
      "dev.zio" %% "zio-test" % zioVersion % Test,
      "dev.zio" %% "zio-test-sbt" % zioVersion % Test,
      "com.dimafeng" %% "testcontainers-scala-postgresql" % "0.41.0" % Test
    ),
    testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework")
  )

lazy val workflowEngine = (project in file("workflow-engine"))
  .dependsOn(domain, effects, persistence)
  .settings(
    name := "workflow-engine",
    libraryDependencies ++= Seq(
      // ZIO
      "dev.zio" %% "zio" % zioVersion,

      // Testing
      "dev.zio" %% "zio-test" % zioVersion % Test,
      "dev.zio" %% "zio-test-sbt" % zioVersion % Test,
      "com.dimafeng" %% "testcontainers-scala-postgresql" % "0.41.0" % Test
    ),
    testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework")
  )
