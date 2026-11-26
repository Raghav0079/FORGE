ThisBuild / scalaVersion := "3.3.6"
ThisBuild / organization := "com.forge"
ThisBuild / version := "0.1.0"

lazy val root = (project in file("."))
  .settings(
    name := "forge-security",
    libraryDependencies ++= Seq(
      "org.http4s" %% "http4s-ember-server" % "0.23.30",
      "org.http4s" %% "http4s-dsl" % "0.23.30",
      "org.http4s" %% "http4s-circe" % "0.23.30",
      "io.circe" %% "circe-generic" % "0.14.10",
      "io.circe" %% "circe-parser" % "0.14.10",
      "org.postgresql" % "postgresql" % "42.7.7",
      "org.scalameta" %% "munit" % "1.1.0" % Test
    ),
    assembly / mainClass := Some("com.forge.security.Main"),
    Test / fork := true
  )
