from fastapi.testclient import TestClient
from app.main import app

client=TestClient(app)

def test_health():
    r=client.get('/health')
    assert r.status_code==200 and r.json()['version']=='1.6.0'

def test_candidate_and_feedback(tmp_path, monkeypatch):
    import app.main as m
    monkeypatch.setattr(m,'DB_PATH',tmp_path/'test.db')
    r=client.post('/hunter/v2/candidates',json={'title':'Peluang usaha','description':'uji','evidence_count':2,'cost_known':True,'buyer_known':True,'legal_clear':True})
    assert r.status_code==200
    cid=r.json()['id']
    assert client.get('/hunter/v2/candidates').status_code==200
    f=client.post(f'/hunter/v2/candidates/{cid}/feedback',json={'outcome':'pending','note':'perlu cek'})
    assert f.status_code==200
    assert client.get('/hunter/v2/learning').json()['feedback_count']==1

def test_missing_candidate_feedback_is_404(tmp_path, monkeypatch):
    import app.main as m
    monkeypatch.setattr(m,'DB_PATH',tmp_path/'test2.db')
    r=client.post('/hunter/v2/candidates/not-found/feedback',json={'outcome':'failed'})
    assert r.status_code==404
