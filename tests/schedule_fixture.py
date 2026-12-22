"""Generate temporary dates for a fresh, local mock election only."""
import argparse
import datetime as dt
import json

parser=argparse.ArgumentParser()
parser.add_argument("--format",choices=["json","env"],default="json")
parser.add_argument("--registration-seconds",type=int,default=120)
args=parser.parse_args()
if not 30<=args.registration_seconds<=240:
    parser.error("registration seconds must be 30–240")
now=dt.datetime.now(dt.timezone.utc).replace(microsecond=0)
close=now+dt.timedelta(seconds=args.registration_seconds)
schedule={
    "REGISTRATION_OPENS_AT":(now-dt.timedelta(minutes=5)).isoformat(),
    "REGISTRATION_CLOSES_AT":close.isoformat(),
    "VOTING_OPENS_AT":(close+dt.timedelta(seconds=2)).isoformat(),
    "VOTING_CLOSES_AT":(close+dt.timedelta(hours=3)).isoformat(),
}
if args.format=="env":
    for key,value in schedule.items():
        print(f"{key}={value}")
else:
    print(json.dumps(schedule))
