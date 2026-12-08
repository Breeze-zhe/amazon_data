#!/usr/bin/env bash
set -e
BASE="http://localhost:8080"

echo "== create =="
curl -s -X POST "$BASE/api/products" -H 'Content-Type: application/json' -d '{
  "asin": "B0TEST0001",
  "title": "Smoke Test Product",
  "brand": "TestBrand",
  "category": "Electronics",
  "price": 12.5,
  "rating": 4.1,
  "reviewCount": 10,
  "seller": "Tester",
  "bsr": 999
}'
echo
echo "== duplicate asin (expect 400) =="
curl -s -X POST "$BASE/api/products" -H 'Content-Type: application/json' -d '{
  "asin": "B0TEST0001", "title": "Duplicate"
}'
echo
echo "== validation error (expect 400) =="
curl -s -X POST "$BASE/api/products" -H 'Content-Type: application/json' -d '{
  "asin": "bad", "title": "", "rating": 9
}'
echo
ID=$(curl -s "$BASE/api/products?keyword=B0TEST0001" | sed -E 's/.*"id":([0-9]+).*/\1/')
echo "== created id: $ID =="
echo "== update =="
curl -s -X PUT "$BASE/api/products/$ID" -H 'Content-Type: application/json' -d '{
  "asin": "B0TEST0001",
  "title": "Smoke Test Product (updated)",
  "brand": "TestBrand",
  "category": "Electronics",
  "price": 9.99,
  "rating": 4.4,
  "reviewCount": 11,
  "seller": "Tester",
  "bsr": 888
}'
echo
echo "== detail =="
curl -s "$BASE/api/products/$ID"
echo
echo "== 404 case =="
curl -s "$BASE/api/products/999999"
echo
echo "== delete =="
curl -s -X DELETE "$BASE/api/products/$ID"
echo
echo "== detail after delete (expect 404) =="
curl -s "$BASE/api/products/$ID"
echo
echo "== total after cleanup =="
curl -s "$BASE/api/products?page=1&size=1" | sed -E 's/.*"total":([0-9]+).*/total=\1/'
