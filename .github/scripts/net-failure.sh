# Sourced by net-retry.sh: distinguishes transient download failures from real bugs.
#
#   network_failure <log>   returns 0 when the log shows a transient download error (timeout, reset,
#                           refused connection, unknown host, TLS handshake cutoff, HTTP 408 / 429 / 5xx),
#                           non-zero for everything else (including HTTP 404).

net_failure_pattern='(Received status code (408|429|5[0-9][0-9])|Server returned HTTP response code: (408|429|5[0-9][0-9])|status code: (408|429|5[0-9][0-9])|The requested URL returned error: (408|429|5[0-9][0-9])|Read timed out|[Cc]onnect timed out|Connection timed out|[Cc]onnection reset|Connection refused|Remote host terminated the handshake|[Uu]nknownHostException|Could not resolve host|Temporary failure in name resolution|No route to host|Network is unreachable|SSLHandshakeException|Premature end of Content-Length|Got socket exception|SocketTimeoutException|SocketException|Operation timed out|transfer closed with|These libraries failed to download)'

network_failure() {
  [ -f "$1" ] && grep -Eq "${net_failure_pattern}" "$1"
}
