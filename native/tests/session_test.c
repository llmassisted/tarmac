// Exercise the actual RTSP dispatcher without opening sockets or needing a TV.
#include "httpd.c"
#include "raop.c"

static int starts, stops;
static void started(void *ctx) { starts++; }
static void stopped(void *ctx) { stops++; }
static void feedback(void *ctx) {}
static void audio(void *ctx, raop_ntp_t *ntp, audio_decode_struct *data) {}
static void video(void *ctx, raop_ntp_t *ntp, video_decode_struct *data) {}

static raop_conn_t *add_client(httpd_t *server, int index) {
    unsigned char addr[] = {127, 0, 0, 1};
    assert(httpd_add_connection(server, 0, addr, 4, addr, 4, 0) == 0);
    return server->connections[index].user_data;
}

int main(void) {
    raop_callbacks_t callbacks = {
        .audio_process = audio, .video_process = video, .conn_feedback = feedback,
        .conn_init = started, .conn_destroy = stopped
    };
    raop_t *receiver = raop_init(&callbacks);
    assert(receiver && !raop_init2(receiver, 1, "02:00:00:00:00:01", ""));
    int err = 0;
    dnssd_t *dns = dnssd_init("Tarmac", 6, "\x02\0\0\0\0\x01", 6, &err, 1);
    assert(dns && !err);
    raop_set_dnssd(receiver, dns);
    httpd_t *server = receiver->httpd;
    raop_conn_t *owner = add_client(server, 0);
    owner->connection_type = CONNECTION_TYPE_RAOP;
    httpd_set_connection_type(server, owner, CONNECTION_TYPE_RAOP);
    set_mirroring(owner, true);
    set_mirroring(owner, true);
    const char *requests[] = {
        "GET /info RTSP/1.0\r\nCSeq: 1\r\n\r\n",
        "GET /info?txtAirPlay RTSP/1.0\r\n\r\n",
        "OPTIONS * RTSP/1.0\r\nCSeq: 1\r\n\r\n",
        "POST /feedback RTSP/1.0\r\nCSeq: 2\r\nContent-Length: 0\r\n\r\n"
    };
    for (size_t i = 0; i < sizeof(requests) / sizeof(requests[0]); i++) {
        raop_conn_t *probe = add_client(server, 1);
        http_request_t *req = http_request_init();
        http_request_add_data(req, requests[i], strlen(requests[i]));
        assert(http_request_is_complete(req));
        http_response_t *reply = NULL;
        conn_request(probe, req, &reply);
        int len = 0;
        assert(reply && !strncmp(http_response_get_data(reply, &len), "RTSP/1.0 200", 12));
        http_response_destroy(reply);
        http_request_destroy(req);
        httpd_remove_connection(server, &server->connections[1]);
        assert(httpd_get_connection_by_type(server, CONNECTION_TYPE_RAOP, 1) == owner);
        assert(starts == 1 && stops == 0);
    }
    http_request_t *end = http_request_init();
    const char teardown[] = "TEARDOWN * RTSP/1.0\r\nCSeq: 3\r\n\r\n";
    http_request_add_data(end, teardown, sizeof(teardown) - 1);
    http_response_t *reply = NULL;
    conn_request(owner, end, &reply);
    assert(stops == 1);
    http_response_destroy(reply);
    http_request_destroy(end);
    httpd_remove_connection(server, &server->connections[0]);
    assert(starts == 1 && stops == 1);
    raop_destroy(receiver);
    dnssd_destroy(dns);
    puts("Session ownership checks passed");
}
