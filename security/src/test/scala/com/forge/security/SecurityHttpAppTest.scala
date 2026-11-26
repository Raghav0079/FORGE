package com.forge.security

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.circe.Json
import io.circe.syntax.*
import munit.FunSuite
import org.http4s.Header
import org.http4s.Headers
import org.http4s.Method
import org.http4s.Request
import org.http4s.Status
import org.http4s.Uri
import org.http4s.circe.CirceEntityCodec.*
import org.typelevel.ci.CIString

final class SecurityHttpAppTest extends FunSuite:
  test("exposes a service health endpoint"):
    val response = new SecurityHttpApp(new MemoryStore, new ThreatAnalyzer(), "internal-secret")
      .httpApp
      .run(Request[IO](method = Method.GET, uri = Uri.unsafeFromString("/health")))
      .unsafeRunSync()

    assertEquals(response.status, Status.Ok)

  test("rejects event writes without the internal service key"):
    val store = new MemoryStore
    val response = new SecurityHttpApp(store, new ThreatAnalyzer(), "internal-secret")
      .httpApp
      .run(Request[IO](method = Method.POST, uri = Uri.unsafeFromString("/internal/security/events")))
      .unsafeRunSync()

    assertEquals(response.status, Status.Forbidden)
    assertEquals(store.writes, 0)

  test("analyzes and stores authorized security events"):
    val store = new MemoryStore
    val event = SecurityEvent(
      "TASK_SUBMITTED",
      "user-1",
      "192.0.2.1",
      "/api/tasks",
      Json.obj("payload" -> Json.fromString("<script>bad</script>"))
    )
    val request = Request[IO](
      method = Method.POST,
      uri = Uri.unsafeFromString("/internal/security/events")
    )
      .withHeaders(Headers(Header.Raw(CIString("X-Forge-Internal-Key"), "internal-secret")))
      .withEntity(event.asJson)

    val response = new SecurityHttpApp(store, new ThreatAnalyzer(), "internal-secret")
      .httpApp
      .run(request)
      .unsafeRunSync()

    assertEquals(response.status, Status.Created)
    assertEquals(store.writes, 1)
    assert(store.lastAssessment.exists(_.alert))

  test("returns audit history only to authorized internal services"):
    val app = new SecurityHttpApp(new MemoryStore, new ThreatAnalyzer(), "internal-secret")
    val unauthorized = app.httpApp
      .run(Request[IO](method = Method.GET, uri = Uri.unsafeFromString("/internal/security/audit")))
      .unsafeRunSync()
    val authorized = app.httpApp
      .run(
        Request[IO](method = Method.GET, uri = Uri.unsafeFromString("/internal/security/audit"))
          .withHeaders(Headers(Header.Raw(CIString("X-Forge-Internal-Key"), "internal-secret")))
      )
      .unsafeRunSync()

    assertEquals(unauthorized.status, Status.Forbidden)
    assertEquals(authorized.status, Status.Ok)

  private final class MemoryStore extends SecurityEventStore:
    var writes: Int = 0
    var lastAssessment: Option[ThreatAssessment] = None

    override def append(
        event: SecurityEvent,
        assessment: ThreatAssessment
    ): IO[SecurityEventResult] =
      IO {
        writes += 1
        lastAssessment = Some(assessment)
        SecurityEventResult("test-id", assessment.severity, assessment.alert, assessment.reasons)
      }

    override def alerts(): IO[List[SecurityAlert]] = IO.pure(List.empty)
    override def auditLogs(): IO[List[SecurityAuditLog]] = IO.pure(List.empty)
