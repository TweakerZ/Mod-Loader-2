package com.modloader.engine.deploy.plan

class DeploymentPreflightException(
    val result: DeploymentPreflightResult
) : IllegalStateException(result.toDebugSummary())