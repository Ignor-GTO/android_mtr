# Политика конфиденциальности Spectr IT NetMTR-2

_Действует с 11 декабря 2026 года. English version below._

Spectr IT NetMTR-2 — приложение для проверки сетевого подключения: пинг, трассировка MTR, замер скорости, анализ Wi‑Fi и поиск устройств в локальной сети.

## Какие данные обрабатываются

Во время проверки приложение на телефоне собирает:

- модель устройства и версию Android;
- тип сети, локальные IP-адреса, шлюз, DNS-серверы, имя и параметры сети Wi‑Fi, уровень сигнала Wi‑Fi и мобильной сети;
- внешний IP-адрес и название провайдера;
- результаты замеров: задержки, потери, маршрут, скорость;
- адреса, MAC-адреса и имена устройств, которые отвечают в вашей локальной сети.

Разрешение на геолокацию («Устройства поблизости» на Android 13+) нужно только потому, что без него Android не показывает список сетей Wi‑Fi и имя текущей сети. Приложение не определяет и не хранит ваше местоположение.

## Куда уходят данные

У приложения нет своего сервера, и разработчик не получает никаких данных.

Для замеров приложение обращается к общедоступным сервисам. Они видят ваш внешний IP-адрес, как и любой сайт:

- `speed.cloudflare.com`, `1.1.1.1`, `proof.ovh.net` — замер скорости и определение внешнего IP;
- `www.google.com/generate_204` — проверка доступа в интернет;
- `ipinfo.io` — название провайдера для внешнего IP и для адресов маршрута;
- `8.8.8.8`, `2001:4860:4860::8888` и адрес, который вы ввели, — пинг, MTU и трассировка.

Отчёт уходит за пределы телефона только тогда, когда вы сами нажимаете «Отправить» или «Сохранить». В настройках «Отчёт» можно скрыть MAC и имена устройств, имя Wi‑Fi и внешний IP.

## Хранение

Последние 50 отчётов хранятся во внутренней памяти приложения на телефоне (раздел «История проверок»). Их можно удалить в приложении; при удалении приложения они удаляются вместе с ним. Резервное копирование приложения выключено.

## Контакты

Вопросы по этой политике: через страницу приложения в Google Play или в [репозитории проекта](https://github.com/Ignor-GTO/android_mtr/issues).

---

# Spectr IT NetMTR-2 privacy policy

_Effective 11 December 2026._

Spectr IT NetMTR-2 checks a network connection: ping, MTR traceroute, speed test, Wi‑Fi analysis and a local network scan.

**What is processed.** During a check the app collects on the phone: device model and Android version; network type, local IPs, gateway, DNS servers, Wi‑Fi name and parameters, Wi‑Fi and mobile signal strength; public IP and provider name; measurement results; addresses, MAC addresses and names of devices that answer on your local network. Location / Nearby devices permission is needed only because Android hides the Wi‑Fi list and current network name without it. The app does not determine or store your location.

**Where data goes.** The app has no server of its own and the developer receives no data. For measurements it contacts public services that see your public IP like any website: speed.cloudflare.com, 1.1.1.1, proof.ovh.net, www.google.com/generate_204, ipinfo.io, 8.8.8.8, 2001:4860:4860::8888 and the address you enter. A report leaves the phone only when you tap Send or Save. The Report settings can hide MAC addresses, device names, the Wi‑Fi name and the public IP.

**Storage.** The last 50 reports are kept in the app's internal storage (Check history). You can delete them in the app; they are removed when the app is uninstalled. App backup is disabled.

**Contact.** Via the app's Google Play page or the [project repository](https://github.com/Ignor-GTO/android_mtr/issues).
