# Fixes beyond Axis 1.4

## General fixes

- **AXIS-2875 — Java 6 compatibility:** Updated the SAAJ dependency and test configuration, and renamed a method that conflicts with a Java 6 superclass method.
- **AXIS-2909 — concurrency:** `JavaServiceDesc` copies operation overloads to an array before sorting, avoiding concurrent modification issues when requests access the shared overload collection.
- **WSDL2Java `deploy.wsdd` namespace declarations:** `JavaDeployWriter` moves the namespace declarations that EMF writes on the root `<deployment>` element onto each generated `<service>`, including prefixes that start with `xml`, such as `xml-soap` for Axis `Map` types. A service copied into another WSDD document, such as a merged `server-config.wsdd`, keeps the bindings for its QName-valued attributes instead of failing to deploy with `Null qualified name specified`. If the post-processing fails or would change the loaded deployment, a warning is logged and the descriptor is written unchanged. Regression tests cover WSDL2Java output, escaped content and a service merged into another deployment.

## Security fixes

- **CVE-2012-5784 (AXIS-2883) / CVE-2014-3596 (AXIS-2905) — HTTPS hostname verification:** `JSSESocketFactory` checks the requested host against certificate DNS subject alternative names and common names, mitigating hostname-mismatch man-in-the-middle attacks.
- **CVE-2018-8032 (AXIS-2924) — XSS in SOAP response serialization:** `SerializationContext` XML-escapes namespace URIs when writing namespace declarations. A regression test covers a crafted namespace URI.
- **CVE-2023-40743 — unsafe service URL protocols:** `ServiceFactory` filters unsupported protocols, mitigating dangerous lookups such as LDAP when service URLs come from untrusted input. No corresponding AXIS Jira ID was identified.
- **CVE-2023-51441 — SSRF through the admin service:** `ServiceFactory` rejects JNDI names containing unsupported protocols, including IIOP and CORBANAME, mitigating possible SSRF by users with access to the admin service. This applies upstream commit `685c309febc64aa393b2d64a05f90e7eb9f73e06`; no corresponding AXIS Jira ID was identified.
- **CVE-2026-90436 — SOAP fault arbitrary class instantiation:** fault deserialization loads exception classes without initialization and accepts/constructs only `AxisFault` subtypes. Regression tests cover rejecting arbitrary classes while retaining legitimate Axis faults. No corresponding AXIS Jira ID was identified.

## Known issues not fixed

- **CVE-2019-0227 — server-side request forgery:** Advisory reports SSRF in Axis 1.4, but no complete upstream fix was identified. The `ServiceFactory` protocol filtering for CVE-2023-40743 and CVE-2023-51441 is a targeted mitigation and should not be considered a resolution of this advisory. Avoid passing untrusted input to `ServiceFactory.getService`.

These changes are not included in the original Apache Axis 1.4 release. Apache Axis 1.x is end-of-life; migration remains the recommended long-term remediation.
