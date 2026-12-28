"""Real loopback HTTP test, no persistent data, credentials or outside connections."""
import os
import socket
import tempfile
import threading
import time
import uuid
from pathlib import Path
from unittest.mock import patch

import httpx
import uvicorn

import server


def exercise(client):
    def call(token, action, expected=200, **values):
        headers = {'Authorization': 'Bearer ' + token} if token else {}
        data = dict(op=action, request=str(uuid.uuid4()), **values)
        response = client.post('/v1', headers=headers, json=data)
        assert response.status_code == expected, (action, response.status_code)
        if expected == 200:
            assert response.headers['cache-control'] == 'no-store'
        return response.json()

    def login(name):
        with server.tx() as db:
            code = server.grant(db)
        return call('', 'login', code=code, name=name)['token']

    a, b = login('Alex'), login('Bela')
    recipient = call(b, 'feed')['id']
    call(a, 'publish', 403, kind='week', other=recipient, body='Noch offen')
    call(b, 'accept', code=call(a, 'invite')['code'])
    call(a, 'publish', kind='week', other=recipient, body='Wochenziel erreicht')
    assert call(b, 'feed')['week']['done'] == 1
    call(a, 'delete_account')
    call(a, 'feed', 401)
    assert not call(b, 'feed')['posts']
    call(b, 'logout')
    call(b, 'feed', 401)
    with patch.dict(os.environ, CREW_ENABLED='0'):
        call('', 'login', 503)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as tmp, socket.socket() as sock, patch.dict(
        os.environ, CREW_ENABLED='1', CREW_DB=str(Path(tmp) / 'smoke.sqlite')
    ):
        server.init()
        sock.bind(('127.0.0.1', 0))
        url = 'http://127.0.0.1:%d' % sock.getsockname()[1]
        api = uvicorn.Server(uvicorn.Config(server.app, access_log=False, log_level='error'))
        thread = threading.Thread(target=api.run, kwargs={'sockets': [sock]}, daemon=True)
        thread.start()
        try:
            for _ in range(100):
                if api.started:
                    break
                time.sleep(.05)
            assert api.started
            with httpx.Client(base_url=url, trust_env=False) as client:
                exercise(client)
        finally:
            api.should_exit = True
            thread.join(5)
    print('Loopback HTTP account lifecycle passed')
