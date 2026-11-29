proxy_http_version 1.1;
# $http_host keeps the port, so the services see the same origin the browser uses (CORS).
proxy_set_header Host $http_host;
proxy_set_header X-Forwarded-Host $http_host;
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto $forwarded_proto;
proxy_connect_timeout 5s;
proxy_read_timeout 60s;
