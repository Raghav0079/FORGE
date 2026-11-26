package com.forge.security

import cats.effect.IO
import cats.effect.IOApp
import com.comcast.ip4s.Host
import com.comcast.ip4s.Port
import org.http4s.ember.server.EmberServerBuilder

object Main extends IOApp.Simple:
  override def run: IO[Unit] =
    val host = Host.fromString(sys.env.getOrElse("SECURITY_HOST", "0.0.0.0"))
      .getOrElse(throw new IllegalArgumentException("Invalid SECURITY_HOST"))
    val port = Port.fromString(sys.env.getOrElse("SECURITY_PORT", "8081"))
      .getOrElse(throw new IllegalArgumentException("Invalid SECURITY_PORT"))
    val internalKey = sys.env.getOrElse("SECURITY_INTERNAL_KEY", "")
    require(internalKey.nonEmpty, "SECURITY_INTERNAL_KEY must be configured")

    val store = new JdbcSecurityEventStore(
      sys.env.getOrElse("SECURITY_DATABASE_URL", "jdbc:postgresql://localhost:5432/forge_db"),
      sys.env.getOrElse("SECURITY_DATABASE_USER", "forge"),
      sys.env.getOrElse("SECURITY_DATABASE_PASSWORD", "")
    )
    val httpApp = new SecurityHttpApp(store, new ThreatAnalyzer(), internalKey)

    EmberServerBuilder.default[IO]
      .withHost(host)
      .withPort(port)
      .withHttpApp(httpApp.httpApp)
      .build
      .use(_ => IO.never)
