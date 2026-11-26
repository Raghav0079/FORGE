package com.forge.security

import cats.effect.IO
import org.http4s.EntityDecoder
import org.http4s.EntityEncoder
import org.http4s.HttpApp
import org.http4s.HttpRoutes
import org.http4s.Request
import org.http4s.circe.jsonOf
import org.http4s.circe.jsonEncoderOf
import org.http4s.dsl.io.*
import org.typelevel.ci.CIString

import java.security.MessageDigest

final class SecurityHttpApp(
    store: SecurityEventStore,
    analyzer: ThreatAnalyzer,
    internalKey: String
):
  private given EntityDecoder[IO, SecurityEvent] = jsonOf[IO, SecurityEvent]
  private given EntityEncoder[IO, SecurityEventResult] = jsonEncoderOf[IO, SecurityEventResult]
  private given alertListEncoder: EntityEncoder[IO, List[SecurityAlert]] =
    jsonEncoderOf[IO, List[SecurityAlert]]
  private given auditListEncoder: EntityEncoder[IO, List[SecurityAuditLog]] =
    jsonEncoderOf[IO, List[SecurityAuditLog]]

  val httpApp: HttpApp[IO] =
    HttpRoutes.of[IO] {
      case GET -> Root / "health" =>
        Ok("ok")

      case request @ POST -> Root / "internal" / "security" / "events" =>
        if !authorized(request) then Forbidden()
        else
          request.as[SecurityEvent].attempt.flatMap {
            case Left(_) => BadRequest()
            case Right(event) =>
              val assessment = analyzer.analyze(event)
              store.append(event, assessment).flatMap(Created(_))
          }

      case request @ GET -> Root / "internal" / "security" / "alerts" =>
        if !authorized(request) then Forbidden()
        else store.alerts().flatMap(Ok(_))

      case request @ GET -> Root / "internal" / "security" / "audit" =>
        if !authorized(request) then Forbidden()
        else store.auditLogs().flatMap(Ok(_))
    }.orNotFound

  private def authorized(request: Request[IO]): Boolean =
    val supplied = request.headers.get(CIString("X-Forge-Internal-Key"))
      .map(_.head.value)
      .getOrElse("")
    MessageDigest.isEqual(
      supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8),
      internalKey.getBytes(java.nio.charset.StandardCharsets.UTF_8)
    )
