package com.codesphere.sdk

@RequiresOptIn(
    message = "Internal to the Codesphere SDK modules. It may change in any release.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
public annotation class InternalCodesphereApi
