package com.forge.security

import io.circe.Json
import munit.FunSuite

final class ThreatAnalyzerTest extends FunSuite:
  test("detects repeated login failures within a time window"):
    val analyzer = new ThreatAnalyzer(windowMillis = 60_000, bruteForceThreshold = 3)
    val first = analyzer.analyze(event("AUTH_FAILURE", "user-1"), 1_000)
    val second = analyzer.analyze(event("AUTH_FAILURE", "user-1"), 2_000)
    val third = analyzer.analyze(event("AUTH_FAILURE", "user-1"), 3_000)

    assert(!first.alert)
    assert(!second.alert)
    assert(third.alert)
    assert(third.reasons.head.contains("Brute-force"))

  test("expires old rate-limit events before counting abuse"):
    val analyzer = new ThreatAnalyzer(windowMillis = 100, rateLimitThreshold = 2)
    analyzer.analyze(event("RATE_LIMIT_REJECTED", "client-1"), 1_000)
    val assessment = analyzer.analyze(event("RATE_LIMIT_REJECTED", "client-1"), 1_101)

    assert(!assessment.alert)

  test("flags privilege escalation attempts immediately"):
    val assessment = new ThreatAnalyzer().analyze(event("PRIVILEGE_ESCALATION", "user-2"), 1_000)

    assert(assessment.alert)
    assertEquals(assessment.severity, "HIGH")

  test("flags suspicious task payloads"):
    val payloadEvent = event("TASK_SUBMITTED", "user-3").copy(
      details = Json.obj("payload" -> Json.fromString("<script>unexpected</script>"))
    )
    val assessment = new ThreatAnalyzer().analyze(payloadEvent, 1_000)

    assert(assessment.alert)
    assert(assessment.reasons.head.contains("payload"))

  private def event(eventType: String, actor: String): SecurityEvent =
    SecurityEvent(eventType, actor, "192.0.2.10", "/api/test", Json.obj())
