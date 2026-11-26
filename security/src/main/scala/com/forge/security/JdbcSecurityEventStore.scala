package com.forge.security

import cats.effect.IO
import io.circe.Json
import io.circe.parser.parse

import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.UUID
import scala.util.control.NonFatal

final class JdbcSecurityEventStore(url: String, username: String, password: String)
    extends SecurityEventStore:

  override def append(
      event: SecurityEvent,
      assessment: ThreatAssessment
  ): IO[SecurityEventResult] =
    IO.blocking {
      val eventId = UUID.randomUUID()
      val connection = DriverManager.getConnection(url, username, password)
      try
        connection.setAutoCommit(false)
        insertSecurityEvent(connection, eventId, event, assessment)
        insertAuditLog(connection, eventId, event)
        connection.commit()
        SecurityEventResult(
          eventId.toString,
          assessment.severity,
          assessment.alert,
          assessment.reasons
        )
      catch
        case NonFatal(error) =>
          connection.rollback()
          throw error
      finally connection.close()
    }

  override def alerts(): IO[List[SecurityAlert]] =
    IO.blocking {
      val connection = DriverManager.getConnection(url, username, password)
      try
        val statement = connection.prepareStatement(
          """SELECT id, event_type, actor, source_ip, resource, severity,
            |       alert_reasons, details, created_at
            |FROM security_events
            |WHERE is_alert = TRUE
            |ORDER BY created_at DESC
            |LIMIT 200""".stripMargin
        )
        try
          val result = statement.executeQuery()
          try
            val rows = List.newBuilder[SecurityAlert]
            while result.next() do rows += readAlert(result)
            rows.result()
          finally result.close()
        finally statement.close()
      finally connection.close()
    }

  override def auditLogs(): IO[List[SecurityAuditLog]] =
    IO.blocking {
      val connection = DriverManager.getConnection(url, username, password)
      try
        val statement = connection.prepareStatement(
          """SELECT id, event_id, action, actor, details, created_at
            |FROM audit_logs
            |ORDER BY created_at DESC
            |LIMIT 200""".stripMargin
        )
        try
          val result = statement.executeQuery()
          try
            val rows = List.newBuilder[SecurityAuditLog]
            while result.next() do
              rows += SecurityAuditLog(
                result.getObject("id").toString,
                result.getObject("event_id").toString,
                result.getString("action"),
                result.getString("actor"),
                parse(result.getString("details")).getOrElse(Json.obj()),
                result.getTimestamp("created_at").toInstant.toString
              )
            rows.result()
          finally result.close()
        finally statement.close()
      finally connection.close()
    }

  private def insertSecurityEvent(
      connection: Connection,
      eventId: UUID,
      event: SecurityEvent,
      assessment: ThreatAssessment
  ): Unit =
    val statement = connection.prepareStatement(
      """INSERT INTO security_events
        | (id, event_type, actor, source_ip, resource, details, severity, is_alert, alert_reasons)
        | VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb)""".stripMargin
    )
    try
      statement.setObject(1, eventId)
      statement.setString(2, event.eventType)
      statement.setString(3, event.actor)
      statement.setString(4, event.sourceIp)
      statement.setString(5, event.resource)
      statement.setString(6, event.details.noSpaces)
      statement.setString(7, assessment.severity)
      statement.setBoolean(8, assessment.alert)
      statement.setString(9, Json.fromValues(assessment.reasons.map(Json.fromString)).noSpaces)
      statement.executeUpdate()
    finally statement.close()

  private def insertAuditLog(connection: Connection, eventId: UUID, event: SecurityEvent): Unit =
    val statement = connection.prepareStatement(
      """INSERT INTO audit_logs (event_id, action, actor, details)
        | VALUES (?, ?, ?, ?::jsonb)""".stripMargin
    )
    try
      statement.setObject(1, eventId)
      statement.setString(2, event.eventType)
      statement.setString(3, event.actor)
      statement.setString(4, event.details.noSpaces)
      statement.executeUpdate()
    finally statement.close()

  private def readAlert(result: ResultSet): SecurityAlert =
    val reasons = parse(result.getString("alert_reasons"))
      .toOption
      .flatMap(_.asArray)
      .getOrElse(Vector.empty)
      .flatMap(_.asString)
      .toList
    SecurityAlert(
      result.getObject("id").toString,
      result.getString("event_type"),
      result.getString("actor"),
      Option(result.getString("source_ip")).getOrElse(""),
      result.getString("resource"),
      result.getString("severity"),
      reasons,
      parse(result.getString("details")).getOrElse(Json.obj()),
      result.getTimestamp("created_at").toInstant.toString
    )
