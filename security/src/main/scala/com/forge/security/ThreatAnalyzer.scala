package com.forge.security

import io.circe.Codec
import io.circe.Json
import io.circe.generic.semiauto.deriveCodec

import scala.collection.mutable
import scala.util.matching.Regex

final case class SecurityEvent(
    eventType: String,
    actor: String,
    sourceIp: String,
    resource: String,
    details: Json
)

object SecurityEvent:
  given Codec.AsObject[SecurityEvent] = deriveCodec

final case class ThreatAssessment(
    severity: String,
    alert: Boolean,
    reasons: List[String]
)

object ThreatAssessment:
  given Codec.AsObject[ThreatAssessment] = deriveCodec

final class ThreatAnalyzer(
    windowMillis: Long = 60_000,
    bruteForceThreshold: Int = 5,
    rateLimitThreshold: Int = 10
):
  require(windowMillis > 0, "windowMillis must be positive")
  require(bruteForceThreshold > 0, "bruteForceThreshold must be positive")
  require(rateLimitThreshold > 0, "rateLimitThreshold must be positive")

  private val eventTimes = mutable.Map.empty[(String, String), mutable.Queue[Long]]
  private val suspiciousPayload: Regex =
    """(?i)(<\s*script|javascript\s*:|onerror\s*=|union\s+select|drop\s+table|(?:\.\./){2,}|powershell|cmd\.exe)""".r

  def analyze(event: SecurityEvent, nowMillis: Long = System.currentTimeMillis()): ThreatAssessment =
    val eventType = event.eventType.trim.toUpperCase
    val reasons = mutable.ListBuffer.empty[String]
    val actorKey = if event.actor.nonEmpty then event.actor else event.sourceIp

    eventType match
      case "AUTH_FAILURE" | "AUTH_FAILED" =>
        val count = recordAndCount("auth", actorKey, nowMillis)
        if count >= bruteForceThreshold then
          reasons += s"Brute-force login burst: $count failures within the observation window."
      case "RATE_LIMIT_REJECTED" | "RATE_LIMIT" =>
        val count = recordAndCount("rate-limit", actorKey, nowMillis)
        if count >= rateLimitThreshold then
          reasons += s"Repeated rate-limit violations: $count events within the observation window."
      case "PRIVILEGE_ESCALATION" | "ACCESS_DENIED" =>
        reasons += "Privilege escalation or unauthorized access was attempted."
      case "TASK_SUBMITTED" =>
        val payload = event.details.hcursor.get[String]("payload").getOrElse("")
        if payload.length > 10_000 || suspiciousPayload.findFirstIn(payload).nonEmpty then
          reasons += "Task payload matched a suspicious-content rule."
      case _ =>
        ()

    val alert = reasons.nonEmpty
    ThreatAssessment(
      severity = if alert then "HIGH" else "LOW",
      alert = alert,
      reasons = reasons.toList
    )

  private def recordAndCount(category: String, actor: String, nowMillis: Long): Int =
    val queue = eventTimes.getOrElseUpdate((category, actor), mutable.Queue.empty[Long])
    while queue.headOption.exists(_ < nowMillis - windowMillis) do queue.dequeue()
    queue.enqueue(nowMillis)
    queue.size
