package com.forge.security

import cats.effect.IO
import io.circe.Codec
import io.circe.Json
import io.circe.generic.semiauto.deriveCodec

final case class SecurityEventResult(
    eventId: String,
    severity: String,
    alert: Boolean,
    reasons: List[String]
)

object SecurityEventResult:
  given Codec.AsObject[SecurityEventResult] = deriveCodec

final case class SecurityAlert(
    eventId: String,
    eventType: String,
    actor: String,
    sourceIp: String,
    resource: String,
    severity: String,
    reasons: List[String],
    details: Json,
    createdAt: String
)

object SecurityAlert:
  given Codec.AsObject[SecurityAlert] = deriveCodec

final case class SecurityAuditLog(
    logId: String,
    eventId: String,
    action: String,
    actor: String,
    details: Json,
    createdAt: String
)

object SecurityAuditLog:
  given Codec.AsObject[SecurityAuditLog] = deriveCodec

trait SecurityEventStore:
  def append(event: SecurityEvent, assessment: ThreatAssessment): IO[SecurityEventResult]
  def alerts(): IO[List[SecurityAlert]]
  def auditLogs(): IO[List[SecurityAuditLog]]
